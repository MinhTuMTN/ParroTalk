export type LandingLang = "vi" | "en";

export type SkillId = "dictation" | "listening" | "reading" | "writing" | "vocab";

export type SkillPreviewItem = {
  id: SkillId;
  name: string;
  href: string;
  image: string;
  badge: string;
  headline: string;
  description: string;
  highlights: string[];
};

export type LandingCopy = {
  nav: {
    features: string;
    lessons: string;
    vocabulary: string;
    faq: string;
  };
  hero: {
    eyebrow: string;
    title: string;
    subtitle: string;
    primaryCta: string;
    secondaryCta: string;
  };
  bento: {
    eyebrow: string;
    title: string;
    subtitle: string;
    exploreCta: string;
  };
  faq: {
    eyebrow: string;
    title: string;
    items: { question: string; answer: string }[];
  };
  finalCta: {
    title: string;
    subtitle: string;
    button: string;
    pwaNote: string;
  };
  footer: {
    tagline: string;
    contact: string;
    copyright: string;
  };
  skills: SkillPreviewItem[];
};

export const LANDING_COPY: Record<LandingLang, LandingCopy> = {
  vi: {
    nav: {
      features: "Tính năng",
      lessons: "Kho bài học",
      vocabulary: "Từ vựng",
      faq: "Hỏi đáp",
    },
    hero: {
      eyebrow: "Nền tảng luyện tiếng Anh & IELTS toàn diện",
      title: "Nghe sâu hơn. Viết sắc hơn. Nâng band mỗi ngày.",
      subtitle:
        "Từ video chép chính tả từng câu đến phòng thi mô phỏng IELTS và trợ lý viết AI — mọi công cụ luyện tập tinh gọn ở cùng một nơi.",
      primaryCta: "Bắt đầu học miễn phí",
      secondaryCta: "Tạo tài khoản",
    },
    bento: {
      eyebrow: "Hệ sinh thái luyện tập",
      title: "Năm kỹ năng cốt lõi, thiết kế liền mạch.",
      subtitle:
        "Mỗi kỹ năng có không gian làm bài riêng biệt, kết nối trực tiếp với kho từ vựng cá nhân của bạn.",
      exploreCta: "Mở không gian luyện tập",
    },
    faq: {
      eyebrow: "Câu hỏi thường gặp",
      title: "Giải đáp nhanh trước khi bạn bắt đầu.",
      items: [
        {
          question: "Tôi có thể học thử trước khi đăng ký tài khoản không?",
          answer:
            "Có. Bạn có thể bấm \"Bắt đầu học miễn phí\" để vào thẳng kho bài học khám phá nội dung, sau đó tạo tài khoản miễn phí để lưu tiến độ và danh sách từ vựng.",
        },
        {
          question: "ParroTalk phù hợp với trình độ tiếng Anh nào?",
          answer:
            "Từ người mới muốn cải thiện phản xạ nghe chép chính tả qua video ngắn đến người đang ôn luyện IELTS Listening, Reading và Writing theo band mục tiêu.",
        },
        {
          question: "Tính năng Vocabulary lookup hoạt động như thế nào?",
          answer:
            "Bạn có thể tra cứu trực tiếp trong bài đọc hoặc tại trang Tra từ điển để xem nghĩa, phát âm, collocations và phân tích ngữ cảnh AI, rồi lưu vào danh sách cá nhân.",
        },
        {
          question: "Tôi có thể dùng ParroTalk trên điện thoại như một ứng dụng không?",
          answer:
            "Có. ParroTalk hỗ trợ cài đặt dưới dạng Progressive Web App (PWA) trên iOS Safari, Android Chrome và máy tính chỉ trong vài giây.",
        },
      ],
    },
    finalCta: {
      title: "Sẵn sàng nâng band mỗi ngày?",
      subtitle: "Vào thẳng kho bài học hoặc tạo tài khoản miễn phí trong 30 giây.",
      button: "Bắt đầu học ngay",
      pwaNote: "Hỗ trợ cài đặt PWA trên iOS, Android & Desktop.",
    },
    footer: {
      tagline: "Nền tảng luyện nghe chép chính tả và IELTS toàn diện.",
      contact: "Liên hệ",
      copyright: "© 2026 ParroTalk",
    },
    skills: [
      {
        id: "dictation",
        name: "Dictation",
        href: "/library",
        image: "/images/auth/feature-dictation.jpg",
        badge: "98% Accuracy",
        headline: "Nghe chép chính tả qua video thực tế",
        description:
          "Điều chỉnh tốc độ linh hoạt, lặp đoạn thông minh và chấm độ chính xác từng từ ngay khi bạn gõ.",
        highlights: ["Tùy chỉnh tốc độ 0.5x – 1.5x", "Lặp thông minh từng câu", "Chấm lỗi chính tả tức thì"],
      },
      {
        id: "listening",
        name: "Listening",
        href: "/listening",
        image: "/images/auth/feature-listening.jpg",
        badge: "IELTS Exam Room",
        headline: "Phòng thi Listening mô phỏng giao diện thi thật",
        description:
          "Luyện đề theo từng Part hoặc Full Test với bộ đếm giờ, transcript đồng bộ và giải thích đáp án.",
        highlights: ["Giao diện thi thử mô phỏng IELTS", "Transcript đồng bộ theo audio", "Xem lại chi tiết từng câu"],
      },
      {
        id: "reading",
        name: "Reading",
        href: "/reading",
        image: "/images/auth/feature-reading.jpg",
        badge: "Active Highlight",
        headline: "Đọc hiểu chủ động & tra từ ngay trên đoạn văn",
        description:
          "Highlight dẫn chứng, tạo ghi chú cá nhân và tra nghĩa từ vựng trực tiếp mà không rời khỏi bài đọc.",
        highlights: ["Bố cục chia đôi Passage & Câu hỏi", "Highlight & ghi chú nhanh", "Tra từ trực tiếp trên văn bản"],
      },
      {
        id: "writing",
        name: "Writing",
        href: "/writing",
        image: "/images/auth/feature-writing.jpg",
        badge: "AI Guidance",
        headline: "Trợ lý Writing AI theo band mục tiêu",
        description:
          "Chuyển đổi giữa chế độ Gợi ý từng bước và Nâng cấp diễn đạt, tối ưu mạch lạc và từ vựng học thuật.",
        highlights: ["Hai chế độ: Suggestion & Guidance", "Điều chỉnh theo band IELTS / CEFR", "Lưu lịch sử bài viết"],
      },
      {
        id: "vocab",
        name: "Vocabulary",
        href: "/vocabulary/lookup",
        image: "/images/auth/feature-vocab.jpg",
        badge: "AI Context",
        headline: "Tra cứu ngữ cảnh, collocations & lưu danh sách",
        description:
          "Hiểu sâu sắc thái dùng từ trong từng tình huống, xem cụm từ đi kèm tự nhiên và lưu vào bộ ôn tập.",
        highlights: ["Phân tích ngữ cảnh bằng AI", "Collocations & ví dụ thực tế", "Lưu & ôn tập theo danh sách"],
      },
    ],
  },
  en: {
    nav: {
      features: "Features",
      lessons: "Lessons",
      vocabulary: "Vocabulary",
      faq: "FAQ",
    },
    hero: {
      eyebrow: "Complete English & IELTS Practice Platform",
      title: "Listen deeper. Write sharper. Build real fluency.",
      subtitle:
        "From sentence-by-sentence video dictation to simulated IELTS exam rooms and AI writing guidance—every skill in one calm workspace.",
      primaryCta: "Start learning free",
      secondaryCta: "Create account",
    },
    bento: {
      eyebrow: "Learning Ecosystem",
      title: "Five core skills, seamlessly connected.",
      subtitle:
        "Each skill has its own focused workspace, linked directly to your personal vocabulary lists.",
      exploreCta: "Open workspace",
    },
    faq: {
      eyebrow: "FAQ",
      title: "Quick answers before you begin.",
      items: [
        {
          question: "Can I try lessons before creating an account?",
          answer:
            "Yes. Click \"Start learning free\" to jump straight into the lesson library, then create a free account whenever you want to save your progress and word lists.",
        },
        {
          question: "What English levels does ParroTalk support?",
          answer:
            "From learners building listening reflexes with short real-world videos to IELTS candidates preparing Listening, Reading, and Writing for their target band.",
        },
        {
          question: "How does Vocabulary lookup work?",
          answer:
            "Look up any word directly inside Reading passages or the lookup workspace to view meanings, pronunciation, collocations, and AI context—then save it to your lists.",
        },
        {
          question: "Can I install ParroTalk on my phone like an app?",
          answer:
            "Yes. ParroTalk works as an installable Progressive Web App (PWA) on iOS Safari, Android Chrome, and desktop browsers.",
        },
      ],
    },
    finalCta: {
      title: "Ready to raise your band every day?",
      subtitle: "Jump straight into the library or create your free account in 30 seconds.",
      button: "Start learning now",
      pwaNote: "Installable as a PWA on iOS, Android & Desktop.",
    },
    footer: {
      tagline: "Focused English dictation and comprehensive IELTS practice.",
      contact: "Contact",
      copyright: "© 2026 ParroTalk",
    },
    skills: [
      {
        id: "dictation",
        name: "Dictation",
        href: "/library",
        image: "/images/auth/feature-dictation.jpg",
        badge: "98% Accuracy",
        headline: "Real-video dictation with instant word feedback",
        description:
          "Control playback speed, loop tricky sentences, and get word-by-word accuracy hints as you type.",
        highlights: ["Adjustable 0.5x – 1.5x speed", "Smart sentence looping", "Instant word-level check"],
      },
      {
        id: "listening",
        name: "Listening",
        href: "/listening",
        image: "/images/auth/feature-listening.jpg",
        badge: "IELTS Exam Room",
        headline: "Simulated IELTS Listening exam interface",
        description:
          "Practice by Part or Full Test with timed controls, synchronized transcripts, and detailed answer review.",
        highlights: ["Simulated exam interface", "Synchronized audio transcript", "Question-by-question review"],
      },
      {
        id: "reading",
        name: "Reading",
        href: "/reading",
        image: "/images/auth/feature-reading.jpg",
        badge: "Active Highlight",
        headline: "Active passage reading & inline word lookup",
        description:
          "Highlight key evidence, take structured notes, and look up words inline without losing your place.",
        highlights: ["Split-pane Passage & Questions", "Color highlights & study notes", "Inline vocabulary lookup"],
      },
      {
        id: "writing",
        name: "Writing",
        href: "/writing",
        image: "/images/auth/feature-writing.jpg",
        badge: "AI Guidance",
        headline: "AI Writing assistant tailored to your target band",
        description:
          "Switch between step-by-step Guidance and Suggestion rewrites to elevate coherence and academic tone.",
        highlights: ["Suggestion & Guidance modes", "Tailored to IELTS / CEFR targets", "Saved writing history"],
      },
      {
        id: "vocab",
        name: "Vocabulary",
        href: "/vocabulary/lookup",
        image: "/images/auth/feature-vocab.jpg",
        badge: "AI Context",
        headline: "Contextual meanings, collocations & personal lists",
        description:
          "Explore nuanced usage, natural collocations, and pronunciation—then save words to your review lists.",
        highlights: ["AI-powered context analysis", "Natural collocations & examples", "Save to personal review lists"],
      },
    ],
  },
};
