package com.avtgelt.marmaroty.data

object AppData {

    val cities = listOf(
        City(
            id = "istanbul",
            name = "İstanbul",
            transportSystems = listOf(
                TransportSystem(
                    id = "marmaray",
                    name = "Marmaray",
                    lines = listOf(
                        Line(
                            id = "marmaray_halkali_gebze",
                            name = "Halkalı - Gebze",
                            stops = listOf(
                                Stop("TR_IST_MRM_HAL", "Halkalı", 1, 41.018265, 28.766780, isUnderground = false, transferLines = listOf("yht", "b2")),
                                Stop("TR_IST_MRM_MUS", "Mustafa Kemal", 2, 41.006111, 28.773806),
                                Stop("TR_IST_MRM_KUC", "Küçükçekmece", 3, 40.988683, 28.772968, isUnderground = false, transferLines = listOf("brt")),
                                Stop("TR_IST_MRM_FLO", "Florya", 4, 40.972751, 28.787516),
                                Stop("TR_IST_MRM_FLA", "Florya Akvaryum", 5, 40.967762, 28.796904),
                                Stop("TR_IST_MRM_YES", "Yeşilköy", 6, 40.962639, 28.824950),
                                Stop("TR_IST_MRM_YST", "Yeşilyurt", 7, 40.965495, 28.837359),
                                Stop("TR_IST_MRM_ATK", "Ataköy", 8, 40.980216, 28.856108, isUnderground = false, transferLines = listOf("m9")),
                                Stop("TR_IST_MRM_BAK", "Bakırköy", 9, 40.980337, 28.872709, isUnderground = false, transferLines = listOf("yht", "m3")),
                                Stop("TR_IST_MRM_YEN", "Yenimahalle", 10, 40.981710, 28.880979),
                                Stop("TR_IST_MRM_ZEY", "Zeytinburnu", 11, 40.985853, 28.905516, isUnderground = false, transferLines = listOf("t1")),
                                Stop("TR_IST_MRM_KAZ", "Kazlıçeşme", 12, 40.992647, 28.916972, isUnderground = false, transferLines = listOf("t6", "u3")),
                                Stop("TR_IST_MRM_YKP", "Yenikapı", 13, 41.005164, 28.950632, true, transferLines = listOf("t6", "m1a", "m1b", "m2", "ido")),
                                Stop("TR_IST_MRM_SIR", "Sirkeci", 14, 41.014835, 28.977240, true, transferLines = listOf("t1", "t6", "ido", "budo")),
                                Stop("TR_IST_MRM_USK", "Üsküdar", 15, 41.025755, 29.015106, true, transferLines = listOf("m5", "ido")),
                                Stop("TR_IST_MRM_AYR", "Ayrılık Çeşmesi", 16, 41.000320, 29.030469, true, transferLines = listOf("m4")),
                                Stop("TR_IST_MRM_SOG", "Söğütlüçeşme", 17, 40.990837, 29.037679, isUnderground = false, transferLines = listOf("yht", "brt")),
                                Stop("TR_IST_MRM_FEN", "Feneryolu", 18, 40.978754, 29.048884),
                                Stop("TR_IST_MRM_GOZ", "Göztepe", 19, 40.979156, 29.062649, isUnderground = false, transferLines = listOf("m12")),
                                Stop("TR_IST_MRM_ERE", "Erenköy", 20, 40.971663, 29.076403),
                                Stop("TR_IST_MRM_SUA", "Suadiye", 21, 40.960491, 29.088300),
                                Stop("TR_IST_MRM_BOS", "Bostancı", 22, 40.954058, 29.094781, isUnderground = false, transferLines = listOf("yht", "m8", "ido")),
                                Stop("TR_IST_MRM_KUCY", "Küçükyalı", 23, 40.946206, 29.107002),
                                Stop("TR_IST_MRM_IDE", "İdealtepe", 24, 40.937847, 29.114191),
                                Stop("TR_IST_MRM_SUR", "Süreyya Plajı", 25, 40.926836, 29.124189),
                                Stop("TR_IST_MRM_MAL", "Maltepe", 26, 40.920748, 29.133641),
                                Stop("TR_IST_MRM_CEV", "Cevizli", 27, 40.910540, 29.155635),
                                Stop("TR_IST_MRM_ATA", "Atalar", 28, 40.898740, 29.169292),
                                Stop("TR_IST_MRM_BAS", "Başak", 29, 40.890352, 29.177471),
                                Stop("TR_IST_MRM_KAR", "Kartal", 30, 40.888632, 29.191054),
                                Stop("TR_IST_MRM_YUN", "Yunus", 31, 40.884707, 29.210505),
                                Stop("TR_IST_MRM_PEN", "Pendik", 32, 40.880234, 29.231618, isUnderground = false, transferLines = listOf("m10", "yht", "ido", "m4")),
                                Stop("TR_IST_MRM_KAY", "Kaynarca", 33, 40.871414, 29.256163),
                                Stop("TR_IST_MRM_TER", "Tersane", 34, 40.861096, 29.273336),
                                Stop("TR_IST_MRM_GUZ", "Güzelyalı", 35, 40.856940, 29.283470),
                                Stop("TR_IST_MRM_AYD", "Aydıntepe", 36, 40.852477, 29.293211),
                                Stop("TR_IST_MRM_ICM", "İçmeler", 37, 40.845823, 29.300118, isUnderground = false, transferLines = listOf("m4")),
                                Stop("TR_IST_MRM_TUZ", "Tuzla", 38, 40.830057, 29.322325),
                                Stop("TR_IST_MRM_CAY", "Çayırova", 39, 40.810946, 29.347258),
                                Stop("TR_IST_MRM_FAT", "Fatih", 40, 40.807842, 29.364046),
                                Stop("TR_IST_MRM_OSM", "Osmangazi", 41, 40.799346, 29.379850),
                                Stop("TR_IST_MRM_DAR", "Darıca", 42, 40.791597, 29.391888),
                                Stop("TR_IST_MRM_GEB", "Gebze", 43, 40.783937, 29.410729, isUnderground = false, transferLines = listOf("yht"))
                            )
                        )
                    )
                )
            )
        ),
        City(
            id = "ankara",
            name = "Ankara",
            transportSystems = listOf(
                TransportSystem(
                    id = "ankaray",
                    name = "Ankaray",
                    lines = listOf(
                        Line(
                            id = "ankaray_dikimevi_asti",
                            name = "Dikimevi - AŞTİ",
                            stops = listOf(
                                Stop("TR_ANK_A1_DIK", "Dikimevi", 1, 39.9325, 32.8755),
                                Stop("TR_ANK_A1_KUR", "Kurtuluş", 2, 39.9288, 32.8680, transferLines = listOf("baskentray")),
                                Stop("TR_ANK_A1_KOL", "Kolej", 3, 39.9245, 32.8600),
                                Stop("TR_ANK_A1_KIZ", "15 Temmuz Kızılay Milli İrade", 4, 39.9213, 32.8543, transferLines = listOf("m1", "m2", "m4")),
                                Stop("TR_ANK_A1_DEM", "Demirtepe", 5, 39.9242, 32.8465),
                                Stop("TR_ANK_A1_MAL", "Maltepe", 6, 39.9275, 32.8405, transferLines = listOf("yht", "baskentray")),
                                Stop("TR_ANK_A1_ANA", "Anadolu", 7, 39.9318, 32.8315),
                                Stop("TR_ANK_A1_BES", "Beşevler", 8, 39.9310, 32.8220),
                                Stop("TR_ANK_A1_BAH", "Bahçelievler", 9, 39.9265, 32.8125),
                                Stop("TR_ANK_A1_EME", "Emek", 10, 39.9210, 32.8130),
                                Stop("TR_ANK_A1_AST", "AŞTİ", 11, 39.9160, 32.8125)
                            )
                        )
                    )
                ),
                TransportSystem(
                    id = "baskentray",
                    name = "Başkentray",
                    lines = listOf(
                        Line(
                            id = "baskentray_sincan_kayas",
                            name = "Sincan - Kayaş",
                            stops = listOf(
                                Stop("TR_ANK_BKS_SIN", "Sincan", 1, 39.964541989475954, 32.58391581180485),
                                Stop("TR_ANK_BKS_LAL", "Lale", 2, 39.96156777229175, 32.59871791450716),
                                Stop("TR_ANK_BKS_ELV", "Elvankent", 3, 39.95877407288747, 32.611929381098854),
                                Stop("TR_ANK_BKS_ERY", "Eryaman YHT", 4, 39.95578759052605, 32.630545135743056, transferLines = listOf("yht")),
                                Stop("TR_ANK_BKS_OZS", "Özgüneş", 5, 39.951789503323425, 32.649109745767106),
                                Stop("TR_ANK_BKS_ETI", "Etimesgut", 6, 39.949287938388802, 32.66293096187813),
                                Stop("TR_ANK_BKS_HAV", "Hava Durağı", 7, 39.942215151623415, 32.68813569649612),
                                Stop("TR_ANK_BKS_YIL", "Yıldırım", 8, 39.93216004109218, 32.70461543168889),
                                Stop("TR_ANK_BKS_BEH", "Behiçbey", 9, 39.931519420105204, 32.74989862849669),
                                Stop("TR_ANK_BKS_MAR", "Marşandiz", 10, 39.934285804560346, 32.77829684911212),
                                Stop("TR_ANK_BKS_GAZ", "Gazi", 11, 39.94409643595486, 32.81249442295275),
                                Stop("TR_ANK_BKS_HIP", "Hipodrom", 12, 39.945049560081124, 32.825676065219646),
                                Stop("TR_ANK_BKS_ANK", "Ankara Gar", 13, 39.9348104673403, 32.84330795692838, transferLines = listOf("yht")),
                                Stop("TR_ANK_BKS_YEN", "Yenişehir", 14, 39.92904915439259, 32.85780490423734, ),
                                Stop("TR_ANK_BKS_KUR", "Kurtuluş", 15, 39.92898293966028, 32.86828847287254, ),
                                Stop("TR_ANK_BKS_CEB", "Cebeci", 16, 39.93331075442637, 32.87638847588216),
                                Stop("TR_ANK_BKS_DEM", "Demirlibahçe", 17, 39.93985078669232, 32.882678150430586),
                                Stop("TR_ANK_BKS_SAI", "Saimekadın", 18, 39.937475319053654, 32.894649358203),
                                Stop("TR_ANK_BKS_MAM", "Mamak", 19, 39.93150580780889, 32.91132127398659),
                                Stop("TR_ANK_BKS_BAG", "Bağderesi", 20, 39.92582694343551, 32.92322608218891),
                                Stop("TR_ANK_BKS_URE", "Üreğil", 21, 39.92252749346434, 32.93218615134787),
                                Stop("TR_ANK_BKS_KOS", "Köstence", 22, 39.91693953616121, 32.9505672424654),
                                Stop("TR_ANK_BKS_KAY", "Kayaş", 23, 39.91355617467764, 32.96559682696898)
                            )
                        )
                    )
                )
            )
        ),
        City(
            id = "tcdd",
            name = "TCDD",
            transportSystems = listOf(
                TransportSystem(
                    id = "yht",
                    name = "Yüksek Hızlı Tren",
                    lines = listOf(
                        Line(
                            id = "yht_ankara_istanbul",
                            name = "Ankara - İstanbul",
                            stops = listOf(
                                Stop("TR_ANK_YHT_GAR", "Ankara YHT", 1, 39.93473443520942, 32.842907533502924, transferLines = listOf("baskentray", "m1", "m4", "a1")),
                                Stop("TR_ANK_YHT_ERY", "Eryaman YHT Garı", 2, 39.95585222458031, 32.63031824492018, transferLines = listOf("baskentray")),
                                Stop("TR_ANK_YHT_POL", "Polatlı YHT Garı", 3, 39.580387957495766, 32.181252655686386),
                                Stop("TR_ESK_GAR", "Eskişehir Garı", 4, 39.77957973119088, 30.50802838919758),
                                Stop("TR_BIL_BOZ", "Bozüyük YHT Garı", 5, 39.904742253822135, 30.037469639127757),
                                Stop("TR_BIL_BIL", "Bilecik YHT Garı", 6, 40.11584888707633, 30.00034509715986),
                                Stop("TR_SAK_ARI", "Arifiye", 7, 40.71360727719735, 30.355569398151758),
                                Stop("TR_KOC_IZM", "İzmit Garı", 8, 40.76187166658436, 29.91772652602105),
                                Stop("TR_KOC_GEB", "Gebze", 9, 40.783416509927676, 29.411470033056343, transferLines = listOf("marmarayduragi")),
                                Stop("TR_IST_YHT_PEN", "Pendik", 10, 40.880314189826876, 29.2315423241775, transferLines = listOf("marmarayduragi", "m4")),
                                Stop("TR_IST_YHT_BOS", "Bostancı", 11, 40.95400677216429, 29.09446818772053, transferLines = listOf("marmarayduragi", "m8")),
                                Stop("TR_IST_YHT_SOG", "Söğütlüçeşme", 12, 40.991079340032194, 29.037865512536666, transferLines = listOf("marmarayduragi", "brt")),
                                Stop("TR_IST_YHT_BAK", "Bakırköy", 13, 40.980316252702245, 28.872652550436687, transferLines = listOf("marmarayduragi", "m3")),
                                Stop("TR_IST_YHT_HAL", "Halkalı", 14, 41.01813913368435, 28.76673577720654, transferLines = listOf("marmarayduragi", "m1b"))
                            )
                        )
                    )
                )
            )
        )
    )

    private val lineCache: Map<String, Line> by lazy {
        cities.flatMap { it.transportSystems }.flatMap { it.lines }.associateBy { it.id }
    }

    private val allStopsCache: List<Stop> by lazy {
        cities.flatMap { it.transportSystems }.flatMap { it.lines }.flatMap { it.stops }
    }

    private val lineToCityCache: Map<String, String> by lazy {
        val map = mutableMapOf<String, String>()
        cities.forEach { city ->
            city.transportSystems.forEach { system ->
                system.lines.forEach { line ->
                    map[line.id] = city.id
                }
            }
        }
        map
    }

    fun getLineById(lineId: String?): Line? = lineCache[lineId]

    fun getAllStops(): List<Stop> = allStopsCache

    fun getCityIdByLineId(lineId: String?): String? = lineToCityCache[lineId]

    fun findLineByStopNames(startName: String, targetName: String): Line? {
        return lineCache.values.find { line ->
            line.stops.any { it.name.equals(startName, ignoreCase = true) } &&
            line.stops.any { it.name.equals(targetName, ignoreCase = true) }
        }
    }

    // İstasyon Sefer Saatleri (Manuel Veri)
    val Schedules = listOf(
        // Gebze -> Halkalı Yönü
        StationSchedule("Gebze", ScheduleDirection.TOWARDS_HALKALI, "06:05", "22:50", "01:20"),
        StationSchedule("Darıca", ScheduleDirection.TOWARDS_HALKALI, "06:07", "22:52", "01:22"),
        StationSchedule("Osmangazi", ScheduleDirection.TOWARDS_HALKALI, "06:09", "22:54", "01:24"),
        StationSchedule("Fatih", ScheduleDirection.TOWARDS_HALKALI, "06:11", "22:56", "01:26"),
        StationSchedule("Çayırova", ScheduleDirection.TOWARDS_HALKALI, "06:13", "22:58", "01:28"),
        StationSchedule("Tuzla", ScheduleDirection.TOWARDS_HALKALI, "06:03", "23:02", "01:32"),
        StationSchedule("İçmeler", ScheduleDirection.TOWARDS_HALKALI, "06:06", "23:05", "01:35"),
        StationSchedule("Aydıntepe", ScheduleDirection.TOWARDS_HALKALI, "06:08", "23:07", "01:37"),
        StationSchedule("Güzelyalı", ScheduleDirection.TOWARDS_HALKALI, "06:10", "23:09", "01:39"),
        StationSchedule("Tersane", ScheduleDirection.TOWARDS_HALKALI, "06:12", "23:11", "01:41"),
        StationSchedule("Kaynarca", ScheduleDirection.TOWARDS_HALKALI, "06:14", "23:13", "01:43"),
        StationSchedule("Pendik", ScheduleDirection.TOWARDS_HALKALI, "06:02", "23:16", "01:46"),
        StationSchedule("Yunus", ScheduleDirection.TOWARDS_HALKALI, "06:05", "23:19", "01:49"),
        StationSchedule("Kartal", ScheduleDirection.TOWARDS_HALKALI, "06:08", "23:22", "01:52"),
        StationSchedule("Başak", ScheduleDirection.TOWARDS_HALKALI, "06:10", "23:24", "01:54"),
        StationSchedule("Atalar", ScheduleDirection.TOWARDS_HALKALI, "06:12", "23:26", "01:56"),
        StationSchedule("Cevizli", ScheduleDirection.TOWARDS_HALKALI, "06:14", "23:28", "01:58"),
        StationSchedule("Maltepe", ScheduleDirection.TOWARDS_HALKALI, "06:02", "23:31", "02:01"),
        StationSchedule("Süreyya Plajı", ScheduleDirection.TOWARDS_HALKALI, "06:04", "23:33", "02:03"),
        StationSchedule("İdealtepe", ScheduleDirection.TOWARDS_HALKALI, "06:06", "23:35", "02:05"),
        StationSchedule("Küçükyalı", ScheduleDirection.TOWARDS_HALKALI, "06:08", "23:37", "02:07"),
        StationSchedule("Bostancı", ScheduleDirection.TOWARDS_HALKALI, "06:11", "23:40", "02:10"),
        StationSchedule("Suadiye", ScheduleDirection.TOWARDS_HALKALI, "06:13", "23:42", "02:12"),
        StationSchedule("Erenköy", ScheduleDirection.TOWARDS_HALKALI, "06:00", "23:45", "02:15"),
        StationSchedule("Göztepe", ScheduleDirection.TOWARDS_HALKALI, "06:02", "23:47", "02:17"),
        StationSchedule("Feneryolu", ScheduleDirection.TOWARDS_HALKALI, "06:04", "23:49", "02:19"),
        StationSchedule("Söğütlüçeşme", ScheduleDirection.TOWARDS_HALKALI, "06:07", "23:52", "02:22"),
        StationSchedule("Ayrılıkçeşmesi", ScheduleDirection.TOWARDS_HALKALI, "06:10", "23:55", "02:25"),
        StationSchedule("Üsküdar", ScheduleDirection.TOWARDS_HALKALI, "05:59", "23:59", "02:29"),
        StationSchedule("Sirkeci", ScheduleDirection.TOWARDS_HALKALI, "06:03", "00:03", "02:33"),
        StationSchedule("Yenikapı", ScheduleDirection.TOWARDS_HALKALI, "06:06", "00:06", "02:36"),
        StationSchedule("Kazlıçeşme", ScheduleDirection.TOWARDS_HALKALI, "06:10", "00:10", "02:40"),
        StationSchedule("Zeytinburnu", ScheduleDirection.TOWARDS_HALKALI, "06:12", "00:12", "02:42"),
        StationSchedule("Yenimahalle", ScheduleDirection.TOWARDS_HALKALI, "06:02", "00:15", "02:45"),
        StationSchedule("Bakırköy", ScheduleDirection.TOWARDS_HALKALI, "06:04", "00:17", "02:47"),
        StationSchedule("Ataköy", ScheduleDirection.TOWARDS_HALKALI, "06:06", "00:19", "02:49"),
        StationSchedule("Yeşilyurt", ScheduleDirection.TOWARDS_HALKALI, "06:09", "00:22", "02:52"),
        StationSchedule("Yeşilköy", ScheduleDirection.TOWARDS_HALKALI, "06:11", "00:24", "02:54"),
        StationSchedule("Florya Akvaryum", ScheduleDirection.TOWARDS_HALKALI, "06:14", "00:27", "02:57"),
        StationSchedule("Florya", ScheduleDirection.TOWARDS_HALKALI, "06:16", "00:29", "02:59"),
        StationSchedule("Küçükçekmece", ScheduleDirection.TOWARDS_HALKALI, "06:19", "00:32", "03:02"),
        StationSchedule("Mustafa Kemal", ScheduleDirection.TOWARDS_HALKALI, "06:22", "00:35", "03:05"),
        StationSchedule("Halkalı", ScheduleDirection.ARRIVAL_HALKALI, "06:24", "00:37", "03:07"),

        // Halkalı -> Gebze Yönü
        StationSchedule("Halkalı", ScheduleDirection.TOWARDS_GEBZE, "05:58", "22:58", "01:28"),
        StationSchedule("Mustafa Kemal", ScheduleDirection.TOWARDS_GEBZE, "06:01", "23:01", "01:31"),
        StationSchedule("Küçükçekmece", ScheduleDirection.TOWARDS_GEBZE, "06:03", "23:03", "01:33"),
        StationSchedule("Florya", ScheduleDirection.TOWARDS_GEBZE, "06:06", "23:06", "01:36"),
        StationSchedule("Florya Akvaryum", ScheduleDirection.TOWARDS_GEBZE, "06:08", "23:08", "01:38"),
        StationSchedule("Yeşilköy", ScheduleDirection.TOWARDS_GEBZE, "06:11", "23:11", "01:41"),
        StationSchedule("Yeşilyurt", ScheduleDirection.TOWARDS_GEBZE, "06:13", "23:13", "01:43"),
        StationSchedule("Ataköy", ScheduleDirection.TOWARDS_GEBZE, "06:02", "23:16", "01:46"),
        StationSchedule("Bakırköy", ScheduleDirection.TOWARDS_GEBZE, "06:05", "23:19", "01:49"),
        StationSchedule("Yenimahalle", ScheduleDirection.TOWARDS_GEBZE, "06:07", "23:21", "01:51"),
        StationSchedule("Zeytinburnu", ScheduleDirection.TOWARDS_GEBZE, "06:10", "23:24", "01:54"),
        StationSchedule("Kazlıçeşme", ScheduleDirection.TOWARDS_GEBZE, "06:12", "23:26", "01:56"),
        StationSchedule("Yenikapı", ScheduleDirection.TOWARDS_GEBZE, "06:00", "23:30", "02:00"),
        StationSchedule("Sirkeci", ScheduleDirection.TOWARDS_GEBZE, "06:03", "23:33", "02:03"),
        StationSchedule("Üsküdar", ScheduleDirection.TOWARDS_GEBZE, "06:07", "23:37", "02:07"),
        StationSchedule("Ayrılıkçeşmesi", ScheduleDirection.TOWARDS_GEBZE, "06:11", "23:41", "02:11"),
        StationSchedule("Söğütlüçeşme", ScheduleDirection.TOWARDS_GEBZE, "06:00", "23:44", "02:14"),
        StationSchedule("Feneryolu", ScheduleDirection.TOWARDS_GEBZE, "06:02", "23:46", "02:16"),
        StationSchedule("Göztepe", ScheduleDirection.TOWARDS_GEBZE, "06:04", "23:48", "02:18"),
        StationSchedule("Erenköy", ScheduleDirection.TOWARDS_GEBZE, "06:06", "23:50", "02:20"),
        StationSchedule("Suadiye", ScheduleDirection.TOWARDS_GEBZE, "06:09", "23:53", "02:23"),
        StationSchedule("Bostancı", ScheduleDirection.TOWARDS_GEBZE, "06:11", "23:55", "02:25"),
        StationSchedule("Küçükyalı", ScheduleDirection.TOWARDS_GEBZE, "06:14", "23:58", "02:28"),
        StationSchedule("İdealtepe", ScheduleDirection.TOWARDS_GEBZE, "06:00", "00:00", "02:30"),
        StationSchedule("Süreyya Plajı", ScheduleDirection.TOWARDS_GEBZE, "06:02", "00:02", "02:32"),
        StationSchedule("Maltepe", ScheduleDirection.TOWARDS_GEBZE, "06:04", "00:04", "02:34"),
        StationSchedule("Cevizli", ScheduleDirection.TOWARDS_GEBZE, "06:07", "00:07", "02:37"),
        StationSchedule("Atalar", ScheduleDirection.TOWARDS_GEBZE, "06:09", "00:09", "02:39"),
        StationSchedule("Başak", ScheduleDirection.TOWARDS_GEBZE, "06:11", "00:11", "02:41"),
        StationSchedule("Kartal", ScheduleDirection.TOWARDS_GEBZE, "06:13", "00:13", "02:43"),
        StationSchedule("Yunus", ScheduleDirection.TOWARDS_GEBZE, "06:02", "00:16", "02:46"),
        StationSchedule("Pendik", ScheduleDirection.TOWARDS_GEBZE, "06:05", "00:19", "02:49"),
        StationSchedule("Kaynarca", ScheduleDirection.TOWARDS_GEBZE, "06:08", "00:22", "02:52"),
        StationSchedule("Tersane", ScheduleDirection.TOWARDS_GEBZE, "06:10", "00:24", "02:54"),
        StationSchedule("Güzelyalı", ScheduleDirection.TOWARDS_GEBZE, "06:12", "00:26", "02:56"),
        StationSchedule("Aydıntepe", ScheduleDirection.TOWARDS_GEBZE, "06:14", "00:28", "02:58"),
        StationSchedule("İçmeler", ScheduleDirection.TOWARDS_GEBZE, "06:16", "00:30", "03:00"),
        StationSchedule("Tuzla", ScheduleDirection.TOWARDS_GEBZE, "06:19", "00:33", "03:03"),
        StationSchedule("Çayırova", ScheduleDirection.TOWARDS_GEBZE, "06:22", "00:36", "03:06"),
        StationSchedule("Fatih", ScheduleDirection.TOWARDS_GEBZE, "06:25", "00:39", "03:09"),
        StationSchedule("Osmangazi", ScheduleDirection.TOWARDS_GEBZE, "06:27", "00:41", "03:11"),
        StationSchedule("Darıca", ScheduleDirection.TOWARDS_GEBZE, "06:29", "00:43", "03:13"),
        StationSchedule("Gebze", ScheduleDirection.ARRIVAL_GEBZE, "06:31", "00:45", "03:15")
    )
}
