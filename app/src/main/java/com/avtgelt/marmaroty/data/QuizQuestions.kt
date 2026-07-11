package com.avtgelt.marmaroty.data

object QuizQuestions {

    data class Question(
        val text: String,
        val options: List<String>,
        val correctIndex: Int,
        val explanation: String = ""
    )

    // Marmaray istasyon listesi (AppData'dan türetildi)
    private val stops = listOf(
        "Halkalı","Mustafa Kemal","Küçükçekmece","Florya","Florya Akvaryum",
        "Yeşilköy","Yeşilyurt","Ataköy","Bakırköy","Yenimahalle","Zeytinburnu",
        "Kazlıçeşme","Yenikapı","Sirkeci","Üsküdar","Ayrılık Çeşmesi",
        "Söğütlüçeşme","Feneryolu","Göztepe","Erenköy","Suadiye","Bostancı",
        "Küçükyalı","İdealtepe","Süreyya Plajı","Maltepe","Cevizli","Atalar",
        "Başak","Kartal","Yunus","Pendik","Kaynarca","Tersane","Güzelyalı",
        "Aydıntepe","İçmeler","Tuzla","Çayırova","Fatih","Osmangazi","Darıca","Gebze"
    )

    val all: List<Question> = listOf(

        // ── İstasyon Sırası ─────────────────────────────────────────────────
        Question(
            "Halkalı'dan sonra gelen ilk istasyon hangisidir?",
            listOf("Florya", "Mustafa Kemal", "Küçükçekmece", "Ataköy"), 1,
            "Halkalı → Mustafa Kemal → Küçükçekmece sırasıyla gider."
        ),
        Question(
            "Gebze'den önce gelen istasyon hangisidir?",
            listOf("Darıca", "Osmangazi", "Tuzla", "Çayırova"), 0,
            "Darıca, Gebze'den hemen önceki istasyondur."
        ),
        Question(
            "Marmaray'ın kaç istasyonu vardır?",
            listOf("38", "41", "43", "45"), 2,
            "Halkalı'dan Gebze'ye 43 istasyon bulunmaktadır."
        ),
        Question(
            "Aşağıdakilerden hangisi yeraltı (tüp geçit) istasyonudur?",
            listOf("Bakırköy", "Yenikapı", "Göztepe", "Maltepe"), 1,
            "Kazlıçeşme–Ayrılık Çeşmesi arası yeraltındadır, Yenikapı bu aralıktadır."
        ),
        Question(
            "Hangi istasyonda M4 metro hattıyla aktarma yapılabilir?",
            listOf("Üsküdar", "Ayrılık Çeşmesi", "Söğütlüçeşme", "Göztepe"), 1,
            "Ayrılık Çeşmesi'nde M4 hattına aktarma yapılabilir."
        ),
        Question(
            "Bostancı istasyonundan hangi hat ile aktarma yapılamaz?",
            listOf("M8", "YHT", "İDO", "M5"), 3,
            "Bostancı'da M8, YHT ve İDO bağlantısı var; M5 bağlantısı yok."
        ),
        Question(
            "Zeytinburnu istasyonunda hangi hatla aktarma yapılır?",
            listOf("M2", "T1", "M4", "M9"), 1,
            "Zeytinburnu'nda T1 tramvay hattı ile aktarma yapılır."
        ),
        Question(
            "Yenikapı'da kaç farklı ulaşım hattıyla aktarma yapılabilir?",
            listOf("2", "3", "5", "4"), 2,
            "Yenikapı: T6, M1a, M1b, M2 ve İDO — 5 hat."
        ),
        Question(
            "Üsküdar'da hangi metro hattına aktarma yapılır?",
            listOf("M4", "M5", "M6", "M7"), 1,
            "Üsküdar'da M5 Üsküdar–Çekmeköy hattına aktarma yapılır."
        ),
        Question(
            "Pendik'te kaç farklı hat ile aktarma yapılabilir?",
            listOf("2", "3", "4", "5"), 2,
            "Pendik: M10, YHT, İDO ve M4 — 4 hat."
        ),

        // ── Coğrafya & Yön ──────────────────────────────────────────────────
        Question(
            "Marmaray'ın Anadolu yakasındaki son istasyonu hangisidir?",
            listOf("Tuzla", "Pendik", "Gebze", "Darıca"), 2,
            "Hat Gebze'de son bulur."
        ),
        Question(
            "Avrupa yakasındaki ilk istasyon hangisidir?",
            listOf("Sirkeci", "Yenikapı", "Kazlıçeşme", "Halkalı"), 2,
            "Tüp geçitten çıkıldıktan sonra Kazlıçeşme ilk yer üstü Avrupa istasyonudur."
        ),
        Question(
            "Sirkeci istasyonu hangi yakada yer alır?",
            listOf("Anadolu", "Avrupa", "Yeraltında (Boğaz geçişi)", "İkisinin sınırında"), 2,
            "Sirkeci tüp geçit hattındadır, Boğaz'ın altında yeraltındadır."
        ),
        Question(
            "Florya Akvaryum istasyonunun hemen doğusundaki istasyon hangisidir?",
            listOf("Florya", "Yeşilköy", "Yeşilyurt", "Ataköy"), 1,
            "Florya → Florya Akvaryum → Yeşilköy sıralamasıyla gider."
        ),

        // ── Tarife & Süre ───────────────────────────────────────────────────
        Question(
            "Halkalı'dan Gebze'ye ilk tren sabah kaçta kalkar?",
            listOf("05:45", "05:58", "06:10", "06:30"), 1,
            "Halkalı'dan Gebze yönüne ilk kalkış 05:58'dedir."
        ),
        Question(
            "1-7 durak arası Marmaray ücreti ne kadardır? (2024-2025)",
            listOf("10 TL", "12 TL", "15 TL", "18 TL"), 2,
            "1-7 durak için ücret 15 TL'dir."
        ),
        Question(
            "En uzun mesafe (43 durak) Marmaray ücreti ne kadardır?",
            listOf("25 TL", "28 TL", "30 TL", "33 TL"), 3,
            "Maksimum ücret 33 TL'dir."
        ),

        // ── Genel Bilgi ─────────────────────────────────────────────────────
        Question(
            "Marmaray projesi hangi yıl hizmete girmiştir?",
            listOf("2010", "2011", "2013", "2015"), 2,
            "Marmaray 29 Ekim 2013'te hizmete girmiştir."
        ),
        Question(
            "Marmaray tüp geçit tüneli Boğaz'ın kaç metre altından geçer?",
            listOf("37 m", "42 m", "56 m", "60 m"), 2,
            "Tünel Boğaz tabanının yaklaşık 56 metre altından geçmektedir."
        ),
        Question(
            "Kaç istasyon yeraltındadır (tüp geçit bölümü)?",
            listOf("3", "4", "5", "6"), 0,
            "Kazlıçeşme–Ayrılık Çeşmesi arası 3 istasyon (Yenikapı, Sirkeci, Üsküdar) yeraltındadır; Kazlıçeşme ve Ayrılık Çeşmesi yer üstüdür."
        ),
        Question(
            "Pendik'te YHT hızlı tren bağlantısı var mıdır?",
            listOf("Evet", "Hayır", "Sadece hafta içi", "Sadece hafta sonu"), 0,
            "Pendik istasyonunda YHT bağlantısı mevcuttur."
        ),
        Question(
            "Bakırköy istasyonundan M3 metro hattına aktarma yapılabilir mi?",
            listOf("Evet", "Hayır", "Sadece belirli saatlerde", "Aktarma noktası Zeytinburnu'ndadır"), 0,
            "Bakırköy'de M3 hattına aktarma vardır."
        ),
        Question(
            "Göztepe istasyonunda hangi hat ile aktarma yapılır?",
            listOf("M10", "M11", "M12", "M13"), 2,
            "Göztepe istasyonunda M12 hattı ile aktarma yapılır."
        ),
        Question(
            "Söğütlüçeşme'de hangi hattın aktarması bulunur?",
            listOf("M4", "YHT", "M5", "T1"), 1,
            "Söğütlüçeşme'de YHT ve BRT bağlantısı bulunmaktadır."
        ),
        Question(
            "İstasyonlar arasındaki ortalama sürüş süresi ne kadardır?",
            listOf("1-2 dk", "2-3 dk", "4-5 dk", "5-7 dk"), 1,
            "Marmaray istasyonları arasındaki ortalama mesafe 2-3 dakikadır."
        )
    )

    /** Günlük soru — tarihe göre deterministik (aynı gün herkes aynı soruyu görür) */
    fun getDailyQuestion(dayOfYear: Int): Question {
        return all[dayOfYear % all.size]
    }

    /** Quiz için karıştırılmış N soru */
    fun getRandomQuestions(count: Int = 10): List<Question> {
        return all.shuffled().take(count.coerceAtMost(all.size))
    }
}

