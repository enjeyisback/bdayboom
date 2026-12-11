package app.bdayboom.data

import app.bdayboom.data.db.Entry
import app.bdayboom.data.db.Person_group
import java.time.LocalDate

enum class EntryType(val db: String) {
    Birthday("birthday"), Anniversary("anniversary"), Event("event");

    companion object {
        fun of(db: String) = entries.firstOrNull { it.db == db } ?: Birthday
    }
}

enum class Source(val db: String) { Manual("manual"), Contacts("contacts"), Link("link"), Restore("restore") }

data class Person(
    val id: String,
    val type: EntryType,
    val name: String,
    val month: Int,
    val day: Int,
    val year: Int?,
    val groupId: String?,
    val notes: String,
    val remindersEnabled: Boolean,
    val source: String = Source.Manual.db,
    val contactKey: String? = null,
    val photoPath: String? = null,
    val secondLabel: String? = null,
    val secondMonth: Int? = null,
    val secondDay: Int? = null,
    val secondYear: Int? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    /** The person they share their second date with (e.g. a spouse). Both rows point at each other. */
    val partnerId: String? = null,
    /** Not stored: "Neeraj & Sakshi" on the one row that shows the couple's shared date (see [Couples]). */
    val coupleName: String? = null,
)

data class Group(val id: String, val name: String)

/** A person plus everything derived from today's date. */
data class Upcoming(
    val person: Person,
    val next: LocalDate,
    val daysLeft: Int,
    val turning: Int?,
    val eventLabel: String? = null,
) {
    val isToday get() = daysLeft == 0

    /** Who to show: the couple's names for a shared second date, otherwise the person's name. */
    val name: String get() = if (eventLabel != null) person.coupleName ?: person.name else person.name

    companion object {
        fun of(
            p: Person,
            today: LocalDate,
            rule: Feb29Rule,
            eventLabel: String? = null,
            customMonth: Int? = null,
            customDay: Int? = null,
            customYear: Int? = null,
        ): Upcoming {
            val m = customMonth ?: p.month
            val d = customDay ?: p.day
            val y = customYear ?: p.year
            val next = Dates.nextOccurrence(m, d, today, rule)
            return Upcoming(p, next, Dates.daysBetween(today, next), Dates.turning(y, next), eventLabel)
        }
    }
}

internal fun Entry.toPerson() = Person(
    id = id,
    type = EntryType.of(type),
    name = name,
    month = month.toInt(),
    day = day.toInt(),
    year = year?.toInt(),
    groupId = group_id,
    notes = notes,
    remindersEnabled = reminders_enabled == 1L,
    source = source,
    contactKey = contact_lookup_key,
    photoPath = photo_path,
    secondLabel = second_label,
    secondMonth = second_month?.toInt(),
    secondDay = second_day?.toInt(),
    secondYear = second_year?.toInt(),
    createdAt = created_at,
    updatedAt = updated_at,
    partnerId = partner_id,
)

internal fun Person_group.toGroup() = Group(id, name)

/** Partners share one second date. Lists and reminders show it once, under both names. */
object Couples {
    /**
     * For lists and reminders: of each linked pair, one keeps the shared date (with [Person.coupleName] set) and the
     * other drops it, so it shows and reminds once. A link only counts when both are active and point at each other.
     */
    fun merge(people: List<Person>): List<Person> {
        val byId = people.associateBy { it.id }
        return people.map { p ->
            val q = partnerOf(p, byId) ?: return@map p
            if (keeps(p, q)) p.copy(coupleName = listOf(p.name.trim(), q.name.trim()).sortedBy { it.lowercase() }.joinToString(" & "))
            else p.copy(secondLabel = null, secondMonth = null, secondDay = null, secondYear = null)
        }
    }

    fun partnerOf(p: Person, byId: Map<String, Person>): Person? {
        val q = p.partnerId?.let(byId::get) ?: return null
        return q.takeIf { it.partnerId == p.id && p.secondMonth != null && q.secondMonth != null }
    }

    /** The one with reminders on keeps it; on a tie, the lower id, so the choice never flips. */
    private fun keeps(p: Person, q: Person) =
        if (p.remindersEnabled != q.remindersEnabled) p.remindersEnabled else p.id < q.id
}
