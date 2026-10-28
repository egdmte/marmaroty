package com.avtgelt.marmaroty.data.automation

import java.util.UUID

enum class BlockCategory(val title: String) {
    TRIGGER("Tetikleyiciler"),
    LOGIC("Mantık"),
    ACTION("Eylemler"),
    VARIABLE("Değişkenler")
}

enum class TriggerType(
    val title: String,
    val description: String
) {
    AT_STATION("Şu istasyonda", "Bu istasyon algılandığında çalıştır"),
    EVERY_N_STATIONS("Şu kadar istasyonda bir", "Yolculuk boyunca sıralı duraklarda çalıştır"),
    ON_EXIT("İnerken", "Son istasyon algılandığında çalıştır"),
    ON_BOARDING("Bindiğimde", "Sefer başlattığım yerden uzaklaştığımda çalıştır"),
    DISTANCE_TO_DESTINATION("Son durağa şu kadar mesafede", "Şimdiki durak ile son durak arasında"),
    CITY_CHANGE("Şehir değiştirdiğimde", "Şehirlerarası (örn. Kocaeli-İstanbul)"),
    WRONG_DIRECTION("Ters yöne gittiğimde", "Araç ters tarafa gitmeye başladığında"),
    IMMOBILE_SECONDS("Belirli bir saniye hareketsizsem", "Tren uzun bir süre boyunca hareketsizse"),
    SPECIFIC_TIME_IN_JOURNEY("Yolculuk sırasındaysa belirli zamanda", "Belirlediğiniz zamanda Marmarotay açıksa"),
    SPEED_ABOVE("Belirli bir hızın üzerinde", "Aracın saniyelik mesafe aşma hızı arttığında")
}

enum class LogicOperatorType(
    val title: String,
    val description: String,
    val symbol: String
) {
    OR("Veya", "Yukarıdaki veya aşağıdakilerden biri olduğunda", "<>"),
    AND("Ve", "Yukarıdaki ve aşağıdaki her iki durum olduğunda", "<->"),
    NOT("Değilse", "Bu şart sağlanmıyorsa", "⊘")
}

enum class ActionType(
    val title: String,
    val description: String
) {
    MANAGE_SCREEN("Ekranı yönet", "Sırasıyla dokunma aşamalarını takip et"),
    CALL_NUMBER("Numara ara", "Tarifeniz üzerinden bir arama gerçekleştirin"),
    EDIT_CALENDAR("Takvim olayını düzenle", "Olay oluştur, sil veya tamamlandığını işaretle"),
    TTS_SPEAK("Sesli oku", "Günlük bilgileri veya özel bir metni sesli oku"),
    EARLY_ALARM_STOP("Alarmı erkenden çal (seyahati durdur)", "Son istasyon yerine şimdi alarm çal"),
    EXTRA_ALARM_CONTINUE("Fazladan alarm çal ve devam et", "Son istasyondan önce fazladan alarm çal"),
    HTTP_WEBHOOK("İnternet hizmetine istek yolla", "Geliştiriciler için GET/POST aracı"),
    START_STOPWATCH("Kronometre kur", "0'dan başlayarak say"),
    START_TIMER("Zamanlayıcı kur", "0'a kadar geriye say")
}

enum class VariableType(
    val title: String,
    val description: String
) {
    TRANSFER_DEPARTURE_TIME("Aktarmanın olağan ayrılış saati", "Aktarmanın perona varacağı normal saat"),
    NEXT_TRAIN_TIME("En yakın trenden sonraki tren", "Perona varan ilk trenden sonraki trenin saati"),
    CUSTOM_TIME("Belirli bir zaman", "Taksi, elektrikli scooter vb.")
}

data class TriggerConfig(
    val type: TriggerType,
    val params: Map<String, String> = emptyMap()
)

data class ConditionConfig(
    val operator: LogicOperatorType,
    val trigger: TriggerType,
    val params: Map<String, String> = emptyMap()
)

data class ActionConfig(
    val type: ActionType,
    val params: Map<String, String> = emptyMap()
)

data class AutomationRule(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val isEnabled: Boolean = true,
    val trigger: TriggerConfig? = null,
    val conditions: List<ConditionConfig> = emptyList(),
    val action: ActionConfig? = null,
    val createdAt: Long = System.currentTimeMillis()
)
