package com.parrotalk.backend.ielts.nlp;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Lightweight in-memory CEFR lexicon, Coxhead AWL wordlist, and US/UK spelling equivalence helper.
 */
@Component
@Slf4j
public class IeltsLexiconRegistry {

    private static final String CEFR_RESOURCE = "ielts/cefr_lexicon.tsv";
    private static final String AWL_RESOURCE = "ielts/awl_headwords.txt";

    private static final Map<String, String> US_TO_UK_EXPLICIT = buildExplicitPairs();
    private static final Map<String, String> UK_TO_US_EXPLICIT = invertMap(US_TO_UK_EXPLICIT);

    private static final Set<String> OUR_OR_ROOTS = Set.of(
            "armor", "behavior", "candor", "clamor", "color", "demeanor", "endeavor",
            "favor", "flavor", "glamor", "harbor", "honor", "humor", "labor",
            "neighbor", "odor", "parlor", "rancor", "rigor", "rumor", "savor",
            "splendor", "succor", "tumor", "valor", "vapor", "vigor"
    );

    private static final Set<String> ER_RE_US_WORDS = Set.of(
            "caliber", "center", "centers", "centered", "centering",
            "centimeter", "centimeters", "decimeter", "fiber", "fibers",
            "kilometer", "kilometers", "liter", "liters", "luster",
            "meager", "meter", "meters", "millimeter", "millimeters",
            "saber", "sepulcher", "somber", "specter", "theater", "theaters"
    );

    private static final Set<String> DOUBLED_L_STEMS = Set.of(
            "cancel", "channel", "counsel", "dial", "equal", "fuel", "funnel",
            "jewel", "label", "level", "marvel", "medal", "model", "panel",
            "pedal", "quarrel", "rival", "signal", "spiral", "total", "travel",
            "tunnel"
    );

    private static final Set<String> US_ONLY_IZE_EXCLUDE = Set.of(
            "advertise", "advise", "arise", "chastise", "circumcise", "comprise",
            "compromise", "demise", "despise", "devise", "disguise", "enterprise",
            "excise", "exercise", "franchise", "improvise", "incise", "merchandise",
            "premise", "prise", "promise", "revise", "supervise", "surmise",
            "surprise", "televise", "wise"
    );

    private volatile Map<String, String> cefrMap;
    private volatile Set<String> awlSet;

    public String getCefrLevel(String lemmaOrWord) {
        if (lemmaOrWord == null || lemmaOrWord.isBlank()) {
            return null;
        }
        ensureLoaded();
        String key = lemmaOrWord.trim().toLowerCase(Locale.ROOT);
        String direct = cefrMap.get(key);
        if (direct != null) {
            return direct;
        }
        String usEquivalent = UK_TO_US_EXPLICIT.get(key);
        if (usEquivalent != null) {
            return cefrMap.get(usEquivalent);
        }
        if (key.endsWith("ise") && key.length() > 4) {
            return cefrMap.get(key.substring(0, key.length() - 3) + "ize");
        }
        if (key.endsWith("isation") && key.length() > 8) {
            return cefrMap.get(key.substring(0, key.length() - 7) + "ization");
        }
        if (key.endsWith("our") && key.length() > 4) {
            String candidateUs = key.substring(0, key.length() - 3) + "or";
            if (OUR_OR_ROOTS.contains(candidateUs)) {
                return cefrMap.get(candidateUs);
            }
        }
        return null;
    }

    public boolean isAwlWord(String lemmaOrWord) {
        if (lemmaOrWord == null || lemmaOrWord.isBlank()) {
            return false;
        }
        ensureLoaded();
        String key = lemmaOrWord.trim().toLowerCase(Locale.ROOT);
        if (awlSet.contains(key)) {
            return true;
        }
        if (key.endsWith("ise") && key.length() > 4 && awlSet.contains(key.substring(0, key.length() - 3) + "ize")) {
            return true;
        }
        if (key.endsWith("ize") && key.length() > 4 && awlSet.contains(key.substring(0, key.length() - 3) + "ise")) {
            return true;
        }
        String us = UK_TO_US_EXPLICIT.get(key);
        return us != null && awlSet.contains(us);
    }

    /**
     * Checks whether a flagged word and any of LanguageTool's suggestions form a valid US <-> UK spelling variant.
     */
    public boolean isUsUkEquivalentPair(String token, Collection<String> suggestions) {
        if (token == null || token.isBlank() || suggestions == null || suggestions.isEmpty()) {
            return false;
        }
        String lowerToken = token.trim().toLowerCase(Locale.ROOT);
        for (String suggestion : suggestions) {
            if (suggestion == null || suggestion.isBlank()) {
                continue;
            }
            String lowerSuggestion = suggestion.trim().toLowerCase(Locale.ROOT);
            if (lowerToken.equals(lowerSuggestion)) {
                continue;
            }
            if (isEquivalentPair(lowerToken, lowerSuggestion)) {
                return true;
            }
        }
        return false;
    }

    public String classifySpellingVariant(String token) {
        if (token == null || token.isBlank()) {
            return "NEUTRAL";
        }
        String w = token.trim().toLowerCase(Locale.ROOT);
        if (US_TO_UK_EXPLICIT.containsKey(w) || ER_RE_US_WORDS.contains(w)) {
            return "US";
        }
        if (UK_TO_US_EXPLICIT.containsKey(w)) {
            return "UK";
        }
        for (String root : OUR_OR_ROOTS) {
            if (w.equals(root) || w.startsWith(root + "s") || w.startsWith(root + "ed") || w.startsWith(root + "ing")
                    || w.startsWith(root + "ful") || w.startsWith(root + "less") || w.startsWith(root + "al")
                    || w.startsWith("dis" + root) || w.startsWith("un" + root)) {
                return "US";
            }
            String ukRoot = root.substring(0, root.length() - 2) + "our";
            if (w.equals(ukRoot) || w.startsWith(ukRoot + "s") || w.startsWith(ukRoot + "ed") || w.startsWith(ukRoot + "ing")
                    || w.startsWith(ukRoot + "ful") || w.startsWith(ukRoot + "less") || w.startsWith(ukRoot + "al")
                    || w.startsWith("dis" + ukRoot) || w.startsWith("un" + ukRoot)) {
                return "UK";
            }
        }
        for (String stem : DOUBLED_L_STEMS) {
            if (w.equals(stem + "ed") || w.equals(stem + "ing") || w.equals(stem + "er")) {
                return "US";
            }
            if (w.equals(stem + "led") || w.equals(stem + "ling") || w.equals(stem + "ler")) {
                return "UK";
            }
        }
        if (!US_ONLY_IZE_EXCLUDE.contains(w)) {
            if (w.endsWith("ization") || w.endsWith("izations") || w.endsWith("izing") || w.endsWith("ized") || w.endsWith("izes") || w.endsWith("ize")) {
                return "US";
            }
            if (w.endsWith("isation") || w.endsWith("isations") || w.endsWith("ising") || w.endsWith("ised") || w.endsWith("ises") || w.endsWith("ise")) {
                return "UK";
            }
        }
        return "NEUTRAL";
    }

    private boolean isEquivalentPair(String a, String b) {
        if (b.equals(US_TO_UK_EXPLICIT.get(a)) || b.equals(UK_TO_US_EXPLICIT.get(a))) {
            return true;
        }
        // -ize <-> -ise family
        if (matchesIzeIse(a, b) || matchesIzeIse(b, a)) {
            return true;
        }
        // -yze <-> -yse family (analyze/analyse, paralyze/paralyse, catalyze/catalyse)
        if (matchesYzeYse(a, b) || matchesYzeYse(b, a)) {
            return true;
        }
        // -or <-> -our on known valid roots (color/colour, behavior/behaviour, etc.)
        if (matchesOrOur(a, b) || matchesOrOur(b, a)) {
            return true;
        }
        // -er <-> -re (center/centre, meter/metre, etc.)
        if (matchesErRe(a, b) || matchesErRe(b, a)) {
            return true;
        }
        // Doubled-L before suffix (traveling/travelling, canceled/cancelled)
        if (matchesDoubledL(a, b) || matchesDoubledL(b, a)) {
            return true;
        }
        // -log <-> -logue
        if ((a + "ue").equals(b) || (b + "ue").equals(a)) {
            return a.endsWith("log") || b.endsWith("log");
        }
        return false;
    }

    private boolean matchesIzeIse(String us, String uk) {
        if (US_ONLY_IZE_EXCLUDE.contains(us) || US_ONLY_IZE_EXCLUDE.contains(uk)) {
            return false;
        }
        String[][] suffixes = {
                {"ize", "ise"},
                {"izes", "ises"},
                {"ized", "ised"},
                {"izing", "ising"},
                {"ization", "isation"},
                {"izations", "isations"},
                {"izer", "iser"},
                {"izers", "isers"}
        };
        for (String[] pair : suffixes) {
            if (us.endsWith(pair[0]) && uk.endsWith(pair[1])) {
                String stemA = us.substring(0, us.length() - pair[0].length());
                String stemB = uk.substring(0, uk.length() - pair[1].length());
                if (stemA.length() >= 3 && stemA.equals(stemB)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean matchesYzeYse(String us, String uk) {
        String[][] suffixes = {
                {"yze", "yse"},
                {"yzes", "yses"},
                {"yzed", "ysed"},
                {"yzing", "ysing"}
        };
        for (String[] pair : suffixes) {
            if (us.endsWith(pair[0]) && uk.endsWith(pair[1])) {
                String stemA = us.substring(0, us.length() - pair[0].length());
                String stemB = uk.substring(0, uk.length() - pair[1].length());
                if (stemA.length() >= 3 && stemA.equals(stemB)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean matchesOrOur(String us, String uk) {
        for (String root : OUR_OR_ROOTS) {
            String ukRoot = root.substring(0, root.length() - 2) + "our";
            if (us.contains(root) && uk.equals(us.replace(root, ukRoot))) {
                return true;
            }
        }
        return false;
    }

    private boolean matchesErRe(String us, String uk) {
        if (!ER_RE_US_WORDS.contains(us)) {
            return false;
        }
        if (us.endsWith("er") && uk.endsWith("re")) {
            return us.substring(0, us.length() - 2).equals(uk.substring(0, uk.length() - 2));
        }
        if (us.endsWith("ers") && uk.endsWith("res")) {
            return us.substring(0, us.length() - 3).equals(uk.substring(0, uk.length() - 3));
        }
        if (us.endsWith("ered") && uk.endsWith("red")) {
            return us.substring(0, us.length() - 4).equals(uk.substring(0, uk.length() - 3));
        }
        if (us.endsWith("ering") && uk.endsWith("ring")) {
            return us.substring(0, us.length() - 5).equals(uk.substring(0, uk.length() - 4));
        }
        return false;
    }

    private boolean matchesDoubledL(String us, String uk) {
        for (String stem : DOUBLED_L_STEMS) {
            if ((us.equals(stem + "ed") && uk.equals(stem + "led"))
                    || (us.equals(stem + "ing") && uk.equals(stem + "ling"))
                    || (us.equals(stem + "er") && uk.equals(stem + "ler"))
                    || (us.equals(stem + "ers") && uk.equals(stem + "lers"))) {
                return true;
            }
        }
        return false;
    }

    private void ensureLoaded() {
        if (cefrMap != null && awlSet != null) {
            return;
        }
        synchronized (this) {
            if (cefrMap == null) {
                cefrMap = loadCefrLexicon();
            }
            if (awlSet == null) {
                awlSet = loadAwlHeadwords();
            }
        }
    }

    private Map<String, String> loadCefrLexicon() {
        Map<String, String> map = new HashMap<>(10240);
        try {
            ClassPathResource resource = new ClassPathResource(CEFR_RESOURCE);
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.isBlank() || line.startsWith("#")) {
                        continue;
                    }
                    int tab = line.indexOf('\t');
                    if (tab <= 0 || tab + 1 >= line.length()) {
                        continue;
                    }
                    String word = line.substring(0, tab).trim().toLowerCase(Locale.ROOT);
                    String level = line.substring(tab + 1).trim().toUpperCase(Locale.ROOT);
                    if (!word.isEmpty() && !level.isEmpty()) {
                        map.putIfAbsent(word, level);
                    }
                }
            }
            log.info("Loaded {} CEFR lexicon entries for IELTS NLP pre-analysis", map.size());
        } catch (IOException e) {
            log.warn("Failed to load {}: {}", CEFR_RESOURCE, e.getMessage());
        }
        return Collections.unmodifiableMap(map);
    }

    private Set<String> loadAwlHeadwords() {
        Set<String> set = new HashSet<>(1024);
        try {
            ClassPathResource resource = new ClassPathResource(AWL_RESOURCE);
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String trimmed = line.trim().toLowerCase(Locale.ROOT);
                    if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                        continue;
                    }
                    set.add(trimmed);
                }
            }
            log.info("Loaded {} Coxhead AWL headwords for IELTS NLP pre-analysis", set.size());
        } catch (IOException e) {
            log.warn("Failed to load {}: {}", AWL_RESOURCE, e.getMessage());
        }
        return Collections.unmodifiableSet(set);
    }

    private static Map<String, String> buildExplicitPairs() {
        Map<String, String> m = new HashMap<>();
        String[][] pairs = {
                {"aging", "ageing"},
                {"analog", "analogue"},
                {"anemia", "anaemia"},
                {"anesthesia", "anaesthesia"},
                {"artifact", "artefact"},
                {"catalog", "catalogue"},
                {"check", "cheque"},
                {"checkbook", "chequebook"},
                {"curb", "kerb"},
                {"defense", "defence"},
                {"defenses", "defences"},
                {"dialog", "dialogue"},
                {"dialogs", "dialogues"},
                {"draft", "draught"},
                {"enroll", "enrol"},
                {"enrolls", "enrols"},
                {"enrollment", "enrolment"},
                {"esthetic", "aesthetic"},
                {"esthetics", "aesthetics"},
                {"fetus", "foetus"},
                {"fulfill", "fulfil"},
                {"fulfills", "fulfils"},
                {"fulfillment", "fulfilment"},
                {"gray", "grey"},
                {"jewelry", "jewellery"},
                {"judgment", "judgement"},
                {"judgments", "judgements"},
                {"acknowledgment", "acknowledgement"},
                {"likable", "likeable"},
                {"livable", "liveable"},
                {"maneuver", "manoeuvre"},
                {"maneuvers", "manoeuvres"},
                {"mold", "mould"},
                {"molds", "moulds"},
                {"mom", "mum"},
                {"offense", "offence"},
                {"offenses", "offences"},
                {"pajamas", "pyjamas"},
                {"pediatric", "paediatric"},
                {"pediatrics", "paediatrics"},
                {"plow", "plough"},
                {"plows", "ploughs"},
                {"pretense", "pretence"},
                {"program", "programme"},
                {"programs", "programmes"},
                {"skeptic", "sceptic"},
                {"skeptical", "sceptical"},
                {"skepticism", "scepticism"},
                {"skillful", "skilful"},
                {"skillfully", "skilfully"},
                {"smolder", "smoulder"},
                {"specialty", "speciality"},
                {"specialties", "specialities"},
                {"sulfur", "sulphur"},
                {"tire", "tyre"},
                {"tires", "tyres"},
                {"willful", "wilful"},
                {"woolen", "woollen"},
                {"yogurt", "yoghurt"},
                {"encyclopedia", "encyclopaedia"},
                {"archeology", "archaeology"},
                {"archeological", "archaeological"},
                {"medieval", "mediaeval"},
                {"airplane", "aeroplane"},
                {"airplanes", "aeroplanes"},
                {"aluminum", "aluminium"},
                {"cozy", "cosy"},
                {"donut", "doughnut"},
                {"installment", "instalment"},
                {"installments", "instalments"},
                {"percent", "per cent"},
                {"story", "storey"},
                {"stories", "storeys"}
        };
        for (String[] pair : pairs) {
            m.put(pair[0], pair[1]);
        }
        return Collections.unmodifiableMap(m);
    }

    private static Map<String, String> invertMap(Map<String, String> source) {
        Map<String, String> inverted = new HashMap<>(source.size());
        source.forEach((k, v) -> inverted.putIfAbsent(v, k));
        return Collections.unmodifiableMap(inverted);
    }
}
