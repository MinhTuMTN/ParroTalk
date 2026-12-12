const ICONS = {
  terminal: '<path d="M4 17l6-6-6-6M12 19h8"/>',
  home: '<path d="M3 11l9-8 9 8M5 10v10h14V10"/>',
  list: '<path d="M8 6h13M8 12h13M8 18h13M3 6h.01M3 12h.01M3 18h.01"/>',
  clock: '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>',
  play: '<path d="M6 4l14 8-14 8z"/>',
  plus: '<path d="M12 5v14M5 12h14"/>',
  search: '<circle cx="11" cy="11" r="7"/><path d="M21 21l-4.3-4.3"/>',
  lock: '<rect x="4" y="11" width="16" height="10" rx="2"/><path d="M8 11V7a4 4 0 018 0v4"/>',
  x: '<path d="M6 6l12 12M18 6L6 18"/>',
  runs: '<path d="M3 12h4l3-8 4 16 3-8h4"/>',
};

function ops() {
  return {
    nav: [
      { id: 'overview', path: '', label: 'Overview', icon: 'home' },
      { id: 'jobs', path: 'jobs', label: 'Jobs', icon: 'list' },
      { id: 'schedules', path: 'schedules', label: 'Schedules', icon: 'clock' },
      { id: 'runs', path: 'runs', label: 'Runs', icon: 'runs' },
    ],
    presets: [
      { label: 'Hourly', cron: '0 * * * *' }, { label: 'Daily 02:00', cron: '0 2 * * *' },
      { label: 'Weekly', cron: '0 3 * * 0' }, { label: 'Monthly', cron: '0 4 1 * *' },
    ],
    section: 'overview', jobId: null, runId: null,
    jobs: [], runs: [], schedules: [], stats: { running: 0, runs_24h: 0, failures_24h: 0, active_schedules: 0 },
    config: { timezone: '', max_concurrent: 0 },
    job: null, form: {}, preview: '', busy: false,
    runFilter: '', q: '', searchOpen: false,
    viewer: { run: null, status: '', lines: [], filter: '', follow: true, es: null },
    drawer: null, drawerErr: '', upcoming: [],
    toast: '', toastKind: '', now: Date.now() / 1000, _toastT: null, _openSeq: 0, _poll: null,

    async init() {
      await Promise.all([this.loadJobs(), this.loadConfig()]);
      window.addEventListener('hashchange', () => this.route());
      this.route();
      setInterval(() => { this.now = Date.now() / 1000; }, 1000);
      setInterval(() => this.refresh(), 5000);
      this.refresh();
    },

    async api(path, opts = {}) {
      const r = await fetch('/api' + path, {
        method: opts.method || 'GET',
        headers: opts.body ? { 'Content-Type': 'application/json' } : {},
        body: opts.body ? JSON.stringify(opts.body) : undefined,
      });
      if (!r.ok) {
        let d = r.statusText;
        try { d = (await r.json()).detail || d; } catch (e) {}
        throw new Error(typeof d === 'string' ? d : JSON.stringify(d));
      }
      return r.json();
    },
    say(msg, kind = 'ok') {
      this.toast = msg; this.toastKind = kind;
      clearTimeout(this._toastT); this._toastT = setTimeout(() => (this.toast = ''), 4000);
    },
    icon(n) { return `<svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${ICONS[n] || ''}</svg>`; },

    async loadJobs() { this.jobs = await this.api('/jobs'); },
    async loadConfig() { this.config = await this.api('/config'); },
    async refresh() {
      try {
        const [s, runs, sch, jobs] = await Promise.all([
          this.api('/stats'), this.api('/runs?limit=100'), this.api('/schedules'), this.api('/jobs')]);
        this.stats = s; this.runs = runs; this.schedules = sch; this.jobs = jobs;
        if (this.viewer.run && this.active(this.viewer.status)) {
          const r = runs.find(x => x.id === this.viewer.run.id); if (r) this.viewer.run = r;
        }
      } catch (e) { /* offline blip */ }
    },

    // ---- routing ----
    route() {
      const parts = location.hash.replace(/^#\/?/, '').split('/').filter(Boolean);
      const [sec = 'overview', id] = parts;
      this.section = ['overview', 'jobs', 'schedules', 'runs'].includes(sec) ? sec : 'overview';
      this.jobId = this.section === 'jobs' ? id || null : null;
      this.runId = this.section === 'runs' ? id || null : null;
      if (this.jobId) this.openJob(this.jobId);
      else if (this.runId) this.openRun(Number(this.runId));
      else this.closeStream();
      this.refresh();
    },
    get crumbs() {
      const c = [{ label: 'Console', href: '#/' }];
      if (this.section === 'overview') return [{ label: 'Overview' }];
      c.push({ label: { jobs: 'Jobs', schedules: 'Schedules', runs: 'Runs' }[this.section], href: this.jobId || this.runId ? '#/' + this.section : null });
      if (this.jobId) c.push({ label: this.job ? this.job.name : this.jobId });
      if (this.runId) c.push({ label: '#' + this.runId });
      return c;
    },

    // ---- jobs ----
    get matchingJobs() {
      const q = this.q.trim().toLowerCase();
      return q ? this.jobs.filter(j => (j.name + ' ' + j.id).toLowerCase().includes(q)) : [];
    },
    get filteredRuns() {
      return this.runFilter ? this.runs.filter(r => r.job_id === this.runFilter) : this.runs;
    },
    jobOf(id) { return this.jobs.find(j => j.id === id) || { args: [] }; },
    jobName(id) { return (this.jobs.find(j => j.id === id) || {}).name || id; },
    async openJob(id) {
      const seq = ++this._openSeq;
      this.job = null; this.closeStream(); this.viewer = { ...this.viewer, run: null, lines: [], status: '' };
      let job;
      try { job = await this.api('/jobs/' + id); } catch (e) { return this.say(e.message, 'err'); }
      if (seq !== this._openSeq) return;
      this.job = job;
      this.form = {};
      const d = this.defaults(this.job);
      for (const a of this.job.args) this.form[a.name] = d[a.name] ?? (a.kind === 'bool' ? false : '');
      this.refreshPreview();
      try {
        const latest = (await this.api('/runs?limit=1&job=' + id))[0];
        if (seq !== this._openSeq) return;
        if (latest && this.active(latest.status)) this.openRun(latest.id, true);
      } catch (e) {}
    },
    defaults(job) {
      const d = {};
      for (const a of job.args || []) if (a.default !== undefined && a.default !== null) d[a.name] = a.default;
      return d;
    },
    cleanArgs(job, form) {
      const out = {};
      for (const a of job.args) {
        const v = form[a.name];
        if (a.kind === 'bool') { if (v !== undefined && v !== null) out[a.name] = !!v; }
        else if (v !== '' && v !== null && v !== undefined) out[a.name] = v;
      }
      return out;
    },
    async refreshPreview() {
      if (!this.job) return;
      try { this.preview = (await this.api(`/jobs/${this.job.id}/preview`, { method: 'POST', body: this.cleanArgs(this.job, this.form) })).command; }
      catch (e) { this.preview = '⚠ ' + e.message; }
    },
    async runJob() {
      this.busy = true;
      try {
        const { run_id } = await this.api(`/jobs/${this.job.id}/run`, { method: 'POST', body: this.cleanArgs(this.job, this.form) });
        this.say('Run #' + run_id + ' started');
        await this.openRun(run_id, true); this.refresh();
      } catch (e) { this.say(e.message, 'err'); } finally { this.busy = false; }
    },

    // ---- runs / log viewer ----
    active(s) { return s === 'queued' || s === 'running'; },
    closeStream() {
      if (this.viewer.es) { this.viewer.es.close(); this.viewer.es = null; }
      if (this._poll) { clearInterval(this._poll); this._poll = null; }
    },
    async openRun(id, stay = false) {
      const seq = ++this._openSeq;
      this.closeStream();
      let run;
      try { run = await this.api('/runs/' + id); } catch (e) { return this.say(e.message, 'err'); }
      if (seq !== this._openSeq) return;
      this.viewer = { run, status: run.status, lines: [], filter: '', follow: true, es: null, n: 0 };
      const es = new EventSource(`/api/runs/${id}/stream`);
      this.viewer.es = es;
      es.onmessage = ev => this.pushLines(JSON.parse(ev.data));
      es.addEventListener('end', async ev => {
        this.closeStream();
        try {
          this.viewer.run = await this.api('/runs/' + id);
          this.viewer.status = this.viewer.run.status;
        } catch (e) {}
        this.refresh();
      });
      if (this.active(run.status)) {
        this._poll = setInterval(async () => {
          if (!this.viewer.run || this.viewer.run.id !== id) {
            clearInterval(this._poll); this._poll = null; return;
          }
          try {
            const r = await this.api('/runs/' + id);
            this.viewer.status = r.status; this.viewer.run = r;
            if (!this.active(r.status)) { clearInterval(this._poll); this._poll = null; }
          } catch (e) {}
        }, 1500);
      }
      this.viewer.status = run.status;
    },
    pushLines(text) {
      const v = this.viewer;
      for (const t of text.split('\n')) {
        v.n = (v.n || 0) + 1;
        let cls = '';
        if (/\b(ERROR|CRITICAL|Traceback|Exception)\b/.test(t)) cls = 'err';
        else if (/\b(WARN|WARNING)\b/.test(t)) cls = 'warn';
        else if (/\bINFO\b/.test(t)) cls = 'info';
        else if (t.startsWith('$ ') || t.startsWith('[ops]')) cls = 'sys';
        v.lines.push({ n: v.n, t, cls });
      }
      if (v.lines.length > 8000) v.lines.splice(0, v.lines.length - 8000);
      if (v.follow) this.$nextTick(() => document.querySelectorAll('.log').forEach(el => { el.scrollTop = el.scrollHeight; }));
    },
    get visibleLines() {
      const f = this.viewer.filter.toLowerCase();
      const l = f ? this.viewer.lines.filter(x => x.t.toLowerCase().includes(f)) : this.viewer.lines;
      return l.slice(-2500);
    },
    onLogScroll(e) { const el = e.target; this.viewer.follow = el.scrollHeight - el.scrollTop - el.clientHeight < 30; },
    async stopRun(id) {
      try { await this.api(`/runs/${id}/stop`, { method: 'POST' }); this.say('Stopping run #' + id); } catch (e) { this.say(e.message, 'err'); }
    },
    get elapsed() {
      const r = this.viewer.run; if (!r || !r.started_at) return '';
      return this.dur((r.finished_at || this.now) - r.started_at);
    },

    // ---- schedules ----
    openSchedule(s, jobId) {
      this.upcoming = []; this.drawerErr = '';
      if (s) this.drawer = JSON.parse(JSON.stringify(s));
      else {
        const j = this.jobOf(jobId || (this.jobs[0] || {}).id);
        const rawArgs = jobId && this.job ? this.cleanArgs(this.job, this.form) : this.defaults(j);
        const secretNames = new Set((j.args || []).filter(a => a.kind === 'secret').map(a => a.name));
        const args = Object.fromEntries(Object.entries(rawArgs).filter(([k]) => !secretNames.has(k)));
        this.drawer = { id: null, job_id: j.id, cron: '0 2 * * *', timezone: this.config.timezone || 'Asia/Ho_Chi_Minh', args, enabled: true, policy: 'skip', retries: 0 };
      }
      this.previewSchedule();
    },
    async previewSchedule() {
      if (!this.drawer) return;
      try { this.upcoming = (await this.api('/schedules/preview', { method: 'POST', body: { cron: this.drawer.cron, timezone: this.drawer.timezone } })).next; this.drawerErr = ''; }
      catch (e) { this.upcoming = []; this.drawerErr = e.message; }
    },
    async saveSchedule() {
      const d = this.drawer, job = this.jobOf(d.job_id);
      const body = { ...d, args: this.cleanArgs(job, d.args) };
      try {
        await this.api(d.id ? '/schedules/' + d.id : '/schedules', { method: d.id ? 'PUT' : 'POST', body });
        this.drawer = null; this.say('Schedule saved'); this.refresh();
      } catch (e) { this.drawerErr = e.message; }
    },
    async toggleSchedule(s) {
      try { await this.api(`/schedules/${s.id}/toggle`, { method: 'POST' }); }
      catch (e) { this.say(e.message, 'err'); }
      this.refresh();
    },
    async runSchedule(s) {
      try {
        const { run_id } = await this.api(`/schedules/${s.id}/run`, { method: 'POST' });
        location.hash = '#/runs/' + run_id;
      } catch (e) { this.say(e.message, 'err'); }
    },
    async deleteSchedule(s) {
      if (!confirm('Delete this schedule?')) return;
      try { await this.api('/schedules/' + s.id, { method: 'DELETE' }); this.say('Schedule deleted'); }
      catch (e) { this.say(e.message, 'err'); }
      this.refresh();
    },

    // ---- helpers ----
    onKey(e) { if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') { e.preventDefault(); this.$refs.search.focus(); } },
    dotClass(s) { return { success: 'ok', failed: 'bad', running: 'run', queued: 'run', stopped: 'mute' }[s] || 'mute'; },
    dur(sec) { sec = Math.max(0, Math.floor(sec)); const h = Math.floor(sec / 3600), m = Math.floor(sec % 3600 / 60), s = sec % 60; return h ? `${h}h ${m}m` : m ? `${m}m ${String(s).padStart(2, '0')}s` : `${s}s`; },
    duration(r) { return r.started_at ? this.dur((r.finished_at || this.now) - r.started_at) : '—'; },
    fmt(t) { return t ? new Date(t * 1000).toLocaleString('sv-SE', { timeZone: this.config.timezone || undefined }).replace('T', ' ') : '—'; },
    ago(t) { if (!t) return '—'; const d = this.now - t; return d < 60 ? 'just now' : d < 3600 ? Math.floor(d / 60) + 'm ago' : d < 86400 ? Math.floor(d / 3600) + 'h ago' : Math.floor(d / 86400) + 'd ago'; },
    rel(t) { const d = t - this.now; if (d < 0) return 'now'; return d < 60 ? 'in ' + Math.ceil(d) + 's' : d < 3600 ? 'in ' + Math.round(d / 60) + 'm' : d < 86400 ? 'in ' + Math.round(d / 3600) + 'h' : 'in ' + Math.round(d / 86400) + 'd'; },
  };
}
