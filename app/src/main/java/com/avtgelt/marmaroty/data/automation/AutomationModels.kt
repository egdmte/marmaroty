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
    SPEED_ABOVE("Belirli bir hızın üzerinde", "Aracın saniyelik mesafe aşma hızı arttığında"),
    // 2026-11-01 (user's pick from the proposed list)
    STOPS_LEFT("Son durağa şu kadar durak kala", "Belirlediğiniz sayıda durak kaldığında"),
    SIGNAL_LOST("Sinyal kesilince", "Konum bir süre alınamadığında (tünel vb.)"),
    AT_TRANSFER("Aktarma istasyonunda", "Aktarma yapılabilen bir istasyona varınca"),
    // The transfer the user planned on "Nereye?" ("Aktarma ekle"), kept apart from AT_TRANSFER (user)
    PLANNED_TRANSFER("Aktarma yaptığımda", "Planladığınız aktarma istasyonuna varınca")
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
    START_TIMER("Zamanlayıcı kur", "0'a kadar geriye say"),
    // 2026-11-01 (user's pick from the proposed list)
    SHOW_NOTIFICATION("Bildirim göster", "Kendi yazdığınız bir bildirimi gösterin"),
    PAUSE_MEDIA("Müziği duraklat", "Çalan müziği veya videoyu duraklatın"),
    FLASHLIGHT("Fener ile uyar", "Telefonun fenerini birkaç kez yakıp söndürün")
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
    val createdAt: Long = System.currentTimeMillis(),
    // The redesigned editor's chain. Nullable: Gson leaves it null for rules saved before it existed.
    val steps: List<AutomationStep>? = null,
    // "Uygun olmayan durakları bildir" (Figma 523:1364). Nullable: null (older rules) means on.
    val reportUnsupported: Boolean? = null
) {
    val reportsUnsupported: Boolean get() = reportUnsupported != false
}

enum class StepKind { TRIGGER, LOGIC, ACTION }

/** One step of the editor's chain; [type] is a TriggerType / LogicOperatorType / ActionType name. */
data class AutomationStep(
    val kind: StepKind,
    val type: String,
    val params: Map<String, String> = emptyMap()
)

/**
 * Chain rules (user, 2026-10-28): triggers first, then actions. Steps of the same kind are
 * joined by Ve / Veya / Değilse, but Değilse never joins actions; the last trigger is
 * followed directly by the first action, e.g. "Bindiğimde Ve Hız… → POST gönder Ve Alarmı
 * erkenden çal". Variables have no place in the chain yet.
 */
object AutomationChain {

    fun allowedNext(steps: List<AutomationStep>): Set<StepKind> {
        val last = steps.lastOrNull() ?: return setOf(StepKind.TRIGGER)
        return when (last.kind) {
            StepKind.TRIGGER -> setOf(StepKind.LOGIC, StepKind.ACTION)
            StepKind.ACTION -> setOf(StepKind.LOGIC)
            StepKind.LOGIC -> setOfNotNull(steps.lastOrNull { it.kind != StepKind.LOGIC }?.kind)
        }
    }

    /** Değilse (NOT) can follow a trigger, never an action. */
    fun canAddNot(steps: List<AutomationStep>): Boolean =
        steps.lastOrNull()?.kind == StepKind.TRIGGER

    /** Has a trigger and an action and doesn't end on a connector (settings are checked by the UI). */
    fun isComplete(steps: List<AutomationStep>): Boolean =
        steps.any { it.kind == StepKind.TRIGGER } &&
            steps.any { it.kind == StepKind.ACTION } &&
            steps.last().kind != StepKind.LOGIC

    /** Removes one step and any connector that no longer joins two steps of the same kind. */
    fun removeAt(steps: List<AutomationStep>, index: Int): List<AutomationStep> =
        keptAfterRemoving(steps, index).map { steps[it] }

    /** The old indices of the steps [removeAt] keeps, in order (the editor animates them). */
    fun keptAfterRemoving(steps: List<AutomationStep>, index: Int): List<Int> {
        val out = mutableListOf<Int>()
        for (i in steps.indices) {
            if (i == index) continue
            val step = steps[i]
            if (step.kind == StepKind.LOGIC) {
                // A connector needs a step before it, and two connectors never touch
                if (out.lastOrNull()?.let { steps[it].kind != StepKind.LOGIC } == true) out += i
                continue
            }
            val last = out.lastOrNull()?.let { steps[it] }
            if (last?.kind == StepKind.LOGIC) {
                val before = out.getOrNull(out.lastIndex - 1)?.let { steps[it] }
                val joinsSameKind = before?.kind == step.kind &&
                    !(step.kind == StepKind.ACTION && last.type == LogicOperatorType.NOT.name)
                if (!joinsSameKind) out.removeAt(out.lastIndex)
            } else if (last != null && last.kind == step.kind) {
                // Its connector was the removed step: two triggers (or two actions) can't touch,
                // so the step after the removed connector goes too
                continue
            }
            out += i
        }
        return out
    }
}
