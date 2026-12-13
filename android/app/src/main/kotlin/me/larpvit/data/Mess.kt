package me.larpvit.data

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class Meal(val title: String) {
    Breakfast("Breakfast"),
    Lunch("Lunch"),
    Snacks("Snacks"),
    Dinner("Dinner"),
}

data class MealTime(val start: LocalTime, val end: LocalTime)

/** One row of a mess's printed sheet: the days of the month it covers and what each meal is. */
data class MessRow(val dates: List<Int>, val meals: Map<Meal, List<String>>)

/** One month's printed sheet. A day without a row isn't on the sheet: nothing is filled in for it. */
data class MessSheet(
    val month: YearMonth,
    val rows: List<MessRow>,
    val times: Map<Meal, MealTime>,
    val timesNote: String,
    val weekendBreakfast: MealTime? = null,
)

data class Mess(
    val id: String,
    val name: String,
    val hostel: String,
    val sheets: List<MessSheet>,
)

/** What a mess serves on one date, as far as its sheets say. */
sealed interface MessDay {
    data class Menu(val meals: Map<Meal, List<String>>) : MessDay

    /** There's a sheet for the month, but it has no row for this date. */
    data class NotOnSheet(val month: YearMonth) : MessDay

    /** No sheet for the month at all. */
    data object NoSheet : MessDay
}

fun Mess.sheetOn(date: LocalDate): MessSheet? = sheets.firstOrNull { it.month == YearMonth.from(date) }

fun Mess.timesOn(date: LocalDate): Map<Meal, MealTime> {
    val sheet = sheetOn(date) ?: return emptyMap()
    val weekend = sheet.weekendBreakfast
    return if (weekend != null && date.dayOfWeek.value >= 6) sheet.times + (Meal.Breakfast to weekend) else sheet.times
}

fun Mess.on(date: LocalDate): MessDay {
    val sheet = sheetOn(date) ?: return MessDay.NoSheet
    val row = sheet.rows.firstOrNull { date.dayOfMonth in it.dates } ?: return MessDay.NotOnSheet(sheet.month)
    return MessDay.Menu(row.meals)
}

private val clock = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

/** "Sun, 1st Nov". */
fun messDayLabel(date: LocalDate): String {
    val n = date.dayOfMonth
    val suffix = when {
        n in 11..13 -> "th"
        n % 10 == 1 -> "st"
        n % 10 == 2 -> "nd"
        n % 10 == 3 -> "rd"
        else -> "th"
    }
    val day = date.format(DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH))
    val month = date.format(DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH))
    return "$day, $n$suffix $month"
}

fun MealTime.startLabel(): String = start.format(clock)

/** "7:30 AM to 9:30 AM". */
fun MealTime.label(): String = "${start.format(clock)} to ${end.format(clock)}"

data class MealReminder(val at: LocalDateTime, val alert: Alert)

/**
 * The next reminders for the meals you picked, soonest first. A month ahead, so a stretch
 * the sheet doesn't cover still leaves the first meal after it set. Nothing for a day
 * without a menu or a meal without a known time.
 */
fun mealReminders(prefs: AlertPrefs, now: LocalDateTime): List<MealReminder> {
    if (prefs.meals.isEmpty()) return emptyList()
    val mess = Messes.of(prefs.mess)
    return (0L..31L).flatMap { offset ->
        val date = now.toLocalDate().plusDays(offset)
        val menu = mess.on(date) as? MessDay.Menu ?: return@flatMap emptyList()
        Meal.entries.filter { it.name in prefs.meals }.mapNotNull { meal ->
            val time = mess.timesOn(date)[meal] ?: return@mapNotNull null
            val at = date.atTime(time.start).minusMinutes(prefs.beforeMeal.toLong())
            if (!at.isAfter(now)) return@mapNotNull null
            MealReminder(
                at,
                Alert(
                    AlertChannel.Meals,
                    "meal:${mess.id}|$date|${meal.name}",
                    "${meal.title} · ${time.startLabel()}",
                    menu.meals[meal].orEmpty().joinToString(" · "),
                ),
            )
        }
    }.sortedBy { it.at }
}

private fun row(vararg dates: Int, breakfast: String, lunch: String, snacks: String, dinner: String) = MessRow(
    dates.toList(),
    mapOf(
        Meal.Breakfast to breakfast.split(", "),
        Meal.Lunch to lunch.split(", "),
        Meal.Snacks to snacks.split(", "),
        Meal.Dinner to dinner.split(", "),
    ),
)

/** The men's hostel Special Mess sheet for November 2026. It prints no rows for the 10th to 14th or the 24th to 28th. */
private val specialNovember2026 = MessSheet(
    YearMonth.of(2026, 11),
    listOf(
        row(
            1, 15, 29,
            breakfast = "Mix Veg Paratha, Curd, Pickle, Kichidi, Sambar, Chutney, Chocos, Vegetable Salad, Egg bhurji, Water Melon Juice",
            lunch = "Phulka, Dhal, White Rice, Rasam, Appalam, Onion Raitha, Oil Brinjal, Soya Biriyani, Paneer 65, Chicken Biriyani, Ice Cream",
            snacks = "Veg Puff",
            dinner = "Chapathi, Dhal Punjabi, White Rice, Sambar, Rasam, Loose Curd, Peas Pulao, Mixed Veg gravy, Veg Clear Soup, Papaya",
        ),
        row(
            2, 16, 30,
            breakfast = "Poori, Potato Masala, Semiya Kichidi, Chutney, Sundal, Corn Flakes, French Toast, Pineapple Juice",
            lunch = "Pulka, Toor Dhal, Butter Chicken Masala, Poriyal, Paneer Butter Masala, Butter milk, White Rice, Sambar, Rasam, wheel chips, Mothichoor Laddu",
            snacks = "Onion Pakoda",
            dinner = "Roti, Dhal, Poriyal, Onion Uthappam, White Rice, Sambar, Rasam, Tomato Chutney, Jeera Rice, Veg Noodle Soup, Seasonal Fruit",
        ),
        row(
            3, 17,
            breakfast = "Kichidi, Podi Idly, Sambar, Chutney, Masala Omelette, Dates Milkshake, Sauthe Black Chenna Sundal, Chocos",
            lunch = "Pulka, Palak green gram dal, Bisibela Bath, Curd, Potato Chips, White Rice, Rasam, Veg Kolhapuri, Appalam, Badhusa, Poriyal",
            snacks = "Mysore Bonda, Chutney",
            dinner = "Chapathi, Dhal, Veg & Egg Fried Rice, White Rice, Sambar, Rasam, Butter Milk, Baby Corn Manchurian, Poriyal, Hot and Sour Soup, Water Melon",
        ),
        row(
            4, 18,
            breakfast = "Pav Bhaji, Pongal, Sambar, Chutney, Vada, Veg Salad, Corn Flakes, Boiled Egg, Grape Juice",
            lunch = "Phulka, Chicken Chettinadu, Palak Paneer, Dhal, White Rice, Radish Sambar, Rasam, Curd, Poriyal, Rice Papad, Milk Peda",
            snacks = "Spring roll with sauce",
            dinner = "Phulka, Dhal, Aloo capsicum masala, Veg Pulav, White Rice, Sambar, Rasam, Loose curd, Knol Khol Poriyal, Mix Veg Soup, Banana",
        ),
        row(
            5, 19,
            breakfast = "Set Dosa, Vada Curry, Groundnut Chutney, Poha Namkeen, Chocos, Sprouted Moong Dhal, Scrambled Egg, Water Melon Juice",
            lunch = "Chapathi, Dhal Makhani, Malabar Fish Curry, Nargesi Kofta Curry, White Rice, Kara Kulambu, Rasam, Poriyal, Curd, Fryums, Rasamalai",
            snacks = "Sweet corn chat",
            dinner = "Poori, Chenna Masala, Vangi Bath, White Rice, Sambar, Rasam, Loose Curd, Poriyal, Cream of Broccoli Soup, Seasonal Fruit",
        ),
        row(
            6, 20,
            breakfast = "Mixed Veg Paratha, Curd, Rava kitchadi, Chutney, Fresh Juice, Peanut Sundal, Podimas, Corn Flakes",
            lunch = "Phulka, Rajma Dhal, Tandoori Chicken, Poriyal, Paneer Amritsari, White Rice, Sambar, Rasam, Curd, Mix Veg Gravy, Rice Papad, Bread halwa",
            snacks = "Donut",
            dinner = "Phulka, Dhal, Rava Idly, Gosthu, White rice, Sambar, Rasam, Dum Aloo, Butter Milk, Palak Soup, Banana",
        ),
        row(
            7, 21,
            breakfast = "Podi Dosa, Sambar, Chutney, Boiled Egg Masala, Sundal, Fresh Juice, Chocos",
            lunch = "Chapathi, Masoor Dhal, White Rice, Green Peas Masala, Sambar, Poriyal, Rasam, Dahi Vada, Appalam, Dry Jamun",
            snacks = "French Fries",
            dinner = "Phulka, Dhal, Aloo Capsicum Peas Masala, White Rice, Sambar, Rasam, Loose Curd, Dhal Fry, Mint Pulav, Veg Manchow Soup, Egg Fried Rice, Papaya",
        ),
        row(
            8, 22,
            breakfast = "Methi Poori, Chickpea Masala, Boiled Egg, Corn Flakes, Green Gram Sprouts, Fresh Juice",
            lunch = "Phulka, Dhal Fry, White Rice, Brinjal Gravy, Rasam, Fryums, Onion Raitha, Chicken Dum Biriyani, Vegetable Dum Biriyani, Paneer Tikka, Ice Cream",
            snacks = "Pani Puri (5 Nos)",
            dinner = "Phulka, Dhal, Veg Jalfrezi, White Rice, Rasam, Loose Curd, Kashmiri Pulav, Peerkangai Poriyal, Carrot Ginger Soup, Water Melon",
        ),
        row(
            9, 23,
            breakfast = "Aloo Paratha, Curd, Vermicelli upma, Coconut Chutney, Chocos, Vegetable Salad, Boiled Egg Masala, Musk Melon Juice",
            lunch = "Phulka, Urad Dhal, White Rice, Curd, Poriyal, Sambar, Rasam, Kadai Paneer, Makkan Peda, Kadai Chicken Masala, Rice Papad",
            snacks = "White Channa Chat",
            dinner = "Phulka, Dhal Rajma, Podi Dosa, Curd, Coriander Chutney, White Rice, Sambar, Rasam, Butter Milk, Sweet Corn Soup, Poriyal, Banana",
        ),
    ),
    times = mapOf(
        Meal.Breakfast to MealTime(LocalTime.of(7, 30), LocalTime.of(9, 30)),
        Meal.Lunch to MealTime(LocalTime.of(12, 30), LocalTime.of(14, 30)),
        Meal.Snacks to MealTime(LocalTime.of(16, 30), LocalTime.of(18, 15)),
    ),
    timesNote = "Times are the Non-Veg Mess's and may differ here. Dinner's isn't known yet.",
)

private val specialDecember2026 = MessSheet(
    month = YearMonth.of(2026, 12),
    times = mapOf(
        Meal.Breakfast to MealTime(LocalTime.of(7, 0), LocalTime.of(9, 0)),
        Meal.Lunch to MealTime(LocalTime.of(12, 30), LocalTime.of(14, 30)),
        Meal.Snacks to MealTime(LocalTime.of(16, 30), LocalTime.of(18, 15)),
        Meal.Dinner to MealTime(LocalTime.of(19, 0), LocalTime.of(21, 0)),
    ),
    timesNote = "On holidays, breakfast runs from 7:00 AM to 9:30 AM. Breakfast includes bread, butter and jam. Tea, coffee and milk (150 ml) are served with breakfast and snacks. Milk and coffee are served at dinner. Lunch includes dhal powder, ghee and lemon wedges. Vegetable salad is served at lunch and dinner. Seasonal fruit excludes banana, papaya and watermelon.",
    rows = listOf(
        row(
            1, 15, 29,
            breakfast = "Kichidi, Podi Idly, Sambar, Chutney, Masala Omelette, Dates Milkshake, Sauthe Black Chenna Sundal, Chocos",
            lunch = "Pulka, Palak Green Gram Dal, Bisibela Bath, Curd, Potato Chips, White Rice, Rasam, Veg Kolhapuri, Appalam, Poriyal, Chandrakala",
            snacks = "Onion Samosa",
            dinner = "Chapathi, Dhal, Veg Fried Rice with Fried Egg, White Rice, Sambar, Rasam, Butter Milk, Baby Corn Manchurian, Poriyal, Hot and Sour Soup, Water Melon",
        ),
        row(
            2, 16, 30,
            breakfast = "Pav Bhaji, Pongal, Sambar, Chutney, Vada, Veg Salad, Corn Flakes, Boiled Egg, Grape Juice",
            lunch = "Phulka, Chicken Chettinadu, Palak Paneer, Dhal, White Rice, Radish Sambar, Rasam, Curd, Poriyal, Rice Papad, Milk Peda",
            snacks = "Spring Roll with Sauce",
            dinner = "Phulka, Dhal, Aloo Capsicum Masala, Veg Pulav, White Rice, Sambar, Rasam, Loose Curd, Knol Khol Poriyal, Mix Veg Soup, Banana",
        ),
        row(
            3, 17, 31,
            breakfast = "Set Dosa, Vada Curry, Groundnut Chutney, Poha Namkeen, Chocos, Sprouted Moong Dhal, Scrambled Egg, Water Melon Juice",
            lunch = "Chapathi, Dhal Makhani, Malabar Fish Curry, Nargesi Koftha Curry, White Rice, Veg Sambar, Rasam, Poriyal, Curd, Fryums, Rasamalai",
            snacks = "Sweet Corn Chat",
            dinner = "Poori, Chenna Masala, Vangi Bath, White Rice, Sambar, Rasam, Loose Curd, Poriyal, Cream of Broccoli Soup, Seasonal Fruit",
        ),
        row(
            4, 18,
            breakfast = "Mixed Veg Paratha, Curd, Rava Kitchadi, Chutney, Fresh Juice, Peanut Sundal, Podimas, Corn Flakes",
            lunch = "Phulka, Rajma Dhal, Tandoori Chicken, Poriyal, Paneer Amritsari, White Rice, Sambar, Rasam, Curd, Mix Veg Gravy, Rice Papad, Bread Halwa",
            snacks = "Donut",
            dinner = "Phulka, Dhal, Rava Idly, Gosthu, White Rice, Sambar, Rasam, Dum Aloo, Butter Milk, Palak Soup, Banana",
        ),
        row(
            5, 19,
            breakfast = "Masala Dosa, Sambar, Chutney, Boiled Egg Masala, Sundal, Fresh Juice, Chocos",
            lunch = "Chapathi, Masoor Dhal, White Rice, Green Peas Masala, Sambar, Poriyal, Rasam, Dahi Vada, Appalam, Dry Jamun",
            snacks = "French Fries",
            dinner = "Phulka, Dhal, Aloo Capsicum Peas Masala, White Rice, Sambar, Rasam, Loose Curd, Dhal Fry, Mint Pulav, Veg Manchow Soup, Egg Fried Rice, Papaya",
        ),
        row(
            6, 20,
            breakfast = "Methi Poori, Chickpea Masala, Masala Omelette, Corn Flakes, Green Gram Sprouts, Fresh Juice",
            lunch = "Phulka, Dhal Fry, White Rice, Brinjal Gravy, Rasam, Fryums, Onion Raitha, Chicken Dum Biriyani, Vegetable Dum Biriyani, Paneer Tikka, Ice Cream",
            snacks = "Pani Puri (5 Nos)",
            dinner = "Phulka, Dhal, Veg Jalfrezi, White Rice, Rasam, Loose Curd, Veg Pulav, Peerkangai Poriyal, Carrot Ginger Soup, Water Melon",
        ),
        row(
            7, 21,
            breakfast = "Aloo Paratha, Curd, Vermicelli Upma, Coconut Chutney, Chocos, Vegetable Salad, Boiled Egg Masala, Musk Melon Juice",
            lunch = "Phulka, Urad Dhal, White Rice, Curd, Poriyal, Sambar, Rasam, Kadai Paneer, Makkan Peda, Kadai Chicken Masala, Fryums",
            snacks = "White Channa Chat",
            dinner = "Phulka, Dhal Rajma, Podi Dosa, Curd, Coriander Chutney, White Rice, Sambar, Rasam, Butter Milk, Sweet Corn Soup, Poriyal, Banana",
        ),
        row(
            8, 22,
            breakfast = "Poha Namkeen, Idly, Sambar, Chutney, Mixed Sprouts Sundal, Scrambled Egg, Fresh Juice, Chocos",
            lunch = "Phulka, Dhal Tadka, Bisibela Bath, Veg Jalfrezi, White Rice, Rasam, Curd, Cube Potato Fry, Green Gram Sprouts, Kheer",
            snacks = "Aloo Samosa",
            dinner = "Mix Dhal, Methi Chapathi, White Rice, Sambar, Veg Fried Rice with Fried Egg, Rasam, Loose Curd, Gobi Manchurian, Spring Onion Soup, Seasonal Fruit",
        ),
        row(
            9, 23,
            breakfast = "Idly, Sambar, Chutney, Pav Bhaji, Boiled Sweet Corn, Corn Flakes, Boiled Egg, Fresh Juice",
            lunch = "Phulka, Dhal Makani, Rasam, Curd, White Rice, Moore Kulambu, Paneer & Chicken Hariyali, Rice Papad, Poriyal, Kova Mysorepaku",
            snacks = "Cream Bun",
            dinner = "Phulka, Mix Dhal, White Rice, Sambar, Rasam, Loose Curd, Tomato Rice, Veg Shai Kurma, Pumpkin Soup, Papaya",
        ),
        row(
            10, 24,
            breakfast = "Poha Namkeen, Set Dosa, Vada Curry, Sambar, Peanut Chutney, Chocos, Fresh Juice, Scrambled Egg, Vegetable Salad",
            lunch = "Chapathi, Fish Curry, Rajma Dhal Fry, White Rice, Paneer Capsicum Masala, Rasam, Butter Milk, Carrot Poriyal, Rasugulla",
            snacks = "Veg Hot Dog",
            dinner = "Poori, Chenna Masala, White Rice, Sambar, Rasam, Chow Chow Kootu, Ghee Rice, Curd, Lemon Coriander Soup, Seasonal Fruit",
        ),
        row(
            11, 25,
            breakfast = "Gobi Paratha, Curd, Pickle, Kichidi, Sambar, Chutney, Vegetable Salad, Boiled Egg Masala, Grape Juice, Corn Flakes",
            lunch = "Phulka, Dhal, Thanduri Chicken, Paneer Finger, White Rice, Rasam, Green Veg Subzi, Poriyal, Sambar, Curd, Appalam, Dry Jamoon",
            snacks = "Brownie Cake",
            dinner = "Chapathi, Yellow Dhal, Sambar Idly, Peanut Chutney, White Rice, Rasam, Beet Root Poriyal, Loose Curd, Tomato Soup, Banana",
        ),
        row(
            12, 26,
            breakfast = "Masala Dosai, Sambar, Chutney, Cowpea Sundal, Boiled Egg, Papaya Juice, Chocos",
            lunch = "Chapathi, Green Gram Dhal, Kadi Pakora, White Rice, Sambar, Rasam, Curd, Poriyal, Fryums, Jalebi",
            snacks = "French Fries",
            dinner = "Phulka, Green Veg Sabz, Dhal, White Rice, Sambar, Rasam, Loose Curd, Mix Veg Poriyal, Meal Maker Pulav, Mushroom Soup, Veg Fried Rice with Fried Egg, Seasonal Fruit",
        ),
        row(
            13, 27,
            breakfast = "Mix Veg Paratha, Curd, Pickle, Kichidi, Sambar, Chutney, Chocos, Vegetable Salad, Egg Bhurji, Water Melon Juice",
            lunch = "Phulka, Dhal, White Rice, Rasam, Appalam, Onion Raitha, Oil Brinjal, Soya Biriyani, Paneer 65, Chicken Biriyani, Ice Cream",
            snacks = "Veg Puff",
            dinner = "Chapathi, Dhal Punjabi, White Rice, Sambar, Rasam, Loose Curd, Peas Pulao, Mixed Veg Gravy, Veg Clear Soup, Papaya",
        ),
        row(
            14, 28,
            breakfast = "Poori, Potato Masala, Semiya Kichidi, Chutney, Sundal, Corn Flakes, French Toast, Pineapple Juice",
            lunch = "Pulka, Toor Dhal, Butter Chicken Masala, Poriyal, Paneer Butter Masala, Butter Milk, White Rice, Sambar, Rasam, Wheel Chips, Mothichoor Laddu",
            snacks = "Masala Vadai",
            dinner = "Roti, Dhal, Poriyal, Onion Uthappam, White Rice, Sambar, Rasam, Tomato Chutney, Jeera Rice, Veg Noodle Soup, Seasonal Fruit",
        ),
    ),
)

private fun decemberMenu(rows: List<MessRow>) = MessSheet(
    month = YearMonth.of(2026, 12),
    rows = rows,
    times = mapOf(
        Meal.Breakfast to MealTime(LocalTime.of(8, 0), LocalTime.of(9, 0)),
        Meal.Lunch to MealTime(LocalTime.of(13, 30), LocalTime.of(14, 30)),
        Meal.Snacks to MealTime(LocalTime.of(17, 30), LocalTime.of(18, 15)),
        Meal.Dinner to MealTime(LocalTime.of(20, 0), LocalTime.of(21, 0)),
    ),
    weekendBreakfast = MealTime(LocalTime.of(8, 30), LocalTime.of(9, 30)),
    timesNote = "Weekend breakfast runs from 8:30 AM to 9:30 AM.",
)

/** Every mess larpVIT has a sheet for. A new mess or month is one more entry here. */
object Messes {
    val all = listOf(
        Mess(
            id = "mens-special",
            name = "Special Mess",
            hostel = "Men's hostel",
            sheets = listOf(specialNovember2026, specialDecember2026),
        ),
        Mess("mens-veg", "Veg Mess", "Men's hostel", listOf(decemberMenu(listOf(
            row(1, 15, 29,
                breakfast = "Kichidi, Sambar, Chutney, Podi Idly, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Palak Green Gram Dal, Bisibela Bath, White Rice, Rasam, Veg Kolhapuri, Curd, Potato Chips, Appalam",
                snacks = "Onion Samosa, Tea, Coffee, Milk",
                dinner = "Chapathi, Dhal, Veg Rice, Gobi Manchurian, White Rice, Sambar, Rasam, Butter Milk, Water Melon, Poriyal, Milk, Coffee",
            ),
            row(2, 16, 30,
                breakfast = "Pav Bhaji, Pongal, Sambar, Chutney, Vada, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Dhal, Poriyal, White Rice, Radish Sambar, Rasam, Curd, Rice Papad, Palak Paneer",
                snacks = "Raw Banana Bajji, Tea, Coffee, Milk",
                dinner = "Phulka, Dhal, Aloo Capsicum Masala, White Rice, Sambar, Rasam, Veg Pulav, Poriyal, Loose Curd, Banana, Milk, Coffee",
            ),
            row(3, 17, 31,
                breakfast = "Set Dosa, Vada Curry, Groundnut Chutney, Poha Namkeen, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Dhal Makhani, Sabzi, White Rice, Veg Sambar, Rasam, Curd, Keerai Kuttu, Fryums",
                snacks = "Sweet Corn Chat, Tea, Coffee, Milk",
                dinner = "Poori, Chenna Masala, Jeera Rice, Poriyal, White Rice, Sambar, Rasam, Loose Curd, Seasonal Fruit, Milk, Coffee",
            ),
            row(4, 18,
                breakfast = "Mixed Veg Paratha, Curd, Rava Kitchadi, Chutney, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Rajma Dhal, White Rice, Poriyal, Sambar, Rasam, Curd, Paneer Tikka Masala, Rice Papad, Bread Halwa",
                snacks = "Cake, Tea, Coffee, Milk",
                dinner = "Phulka, Dhal, Idly, Peanut Chutney, Dum Aloo, White Rice, Sambar, Rasam, Butter Milk, Banana, Milk, Coffee",
            ),
            row(5, 19,
                breakfast = "Masala Dosa, Sambar, Red Chilli Chutney, Sprout Salad, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Masoor Dhal, Green Peas Masala, White Rice, Rasam, Kadhi Pakora, Sambar, Appalam",
                snacks = "Dahi Vada, Tea, Coffee, Milk",
                dinner = "Phulka, Aloo Capsicum Masala, White Rice, Sambar, Rasam, Loose Curd, Dhal Fry, Mint Pulav, Papaya, Milk, Coffee",
            ),
            row(6, 20,
                breakfast = "Methi Poori, Chickpea Masala, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Dhal Fry, White Rice, Brinjal Gravy, Rasam, Fryums, Onion Raitha, Vegetable Dum Biriyani, Paneer Tikka, Ice Cream",
                snacks = "Sandwich, Tea, Coffee, Milk",
                dinner = "Phulka, Dhal, Veg Jalfrezi, Veg Pulav, White Rice, Sambar, Rasam, Loose Curd, Banana, Milk, Coffee",
            ),
            row(7, 21,
                breakfast = "Aloo Paratha, Curd, Vermicelli Upma, Coconut Chutney, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Urad Dhal, White Rice, Sambar, Rasam, Cabbage Poriyal, Curd, Fryums, Paneer Butter Masala",
                snacks = "White Channa Chat, Tea, Coffee, Milk",
                dinner = "Phulka, Dhal Rajma, Podi Dosa, Curd, Coriander Chutney, White Rice, Sambar, Rasam, Poriyal, Water Melon, Milk, Coffee",
            ),
            row(8, 22,
                breakfast = "Poha Namkeen, Idly, Sambar, Chutney, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Dhal Tadka, Bisibela Bath, Veg Jalfrezi, White Rice, Rasam, Curd, Green Gram Sprouts, Butter Milk, Cube Potato Fry, Kheer",
                snacks = "Veg. Cutlet (2 Nos), Tea, Coffee, Milk",
                dinner = "Mix Dhal, Methi Chapathi, Veg Fried Rice, White Rice, Sambar, Rasam, Loose Curd, Gobi Manchurian, Seasonal Fruit, Milk, Coffee",
            ),
            row(9, 23,
                breakfast = "Idly, Sambar, Chutney, Pav Bhaji, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Dhal Makhani, Rasam, Curd, White Rice, Moore Kulambu, Paneer Butter Masala, Raw Banana Fry, Rice Papad",
                snacks = "Cream Bun, Tea, Coffee, Milk",
                dinner = "Phulka, Mix Dhal, Veg Shahi Kurma, Tomato Rice, White Rice, Sambar, Rasam, Loose Curd, Papaya, Milk, Coffee",
            ),
            row(10, 24,
                breakfast = "Poha Namkeen, Onion Uthappam, Sambar, Peanut Chutney, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Rajma Dal, Aloo Capsicum Masala, White Rice, Sambar, Rasam, Curd, Carrot Poriyal",
                snacks = "Paani Poori (5 Nos), Tea, Coffee, Milk",
                dinner = "Poori, Chenna Masala, White Rice, Sambar, Rasam, Chow Chow Kootu, Curd, Seasonal Fruit, Milk, Coffee",
            ),
            row(11, 25,
                breakfast = "Gobi Paratha, Curd, Pickle, Kitchadi, Coconut Chutney, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Dhal, Paneer Butter Masala, White Rice, Sambar, Rasam, Curd, Appalam, Jamoon",
                snacks = "Masala Vada, Tea, Coffee, Milk",
                dinner = "Chapathi, Yellow Dhal, Sambar, Idly, Peanut Chutney, White Rice, Rasam, Beet Root Poriyal, Loose Curd, Banana, Milk, Coffee",
            ),
            row(12, 26,
                breakfast = "Masala Dosai, Sambar, Chutney, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Chapathi, Green Gram Dhal, Kadi Pakora, White Rice, Sambar, Rasam, Curd, Poriyal, Fryums",
                snacks = "Aloo Samosa, Rose Milk, Tea, Coffee, Milk",
                dinner = "Phulka, Dhal, Green Veg Sabzi, White Rice, Sambar, Rasam, Loose Curd, Mix Veg Poriyal, Seasonal Fruit, Milk, Coffee",
            ),
            row(13, 27,
                breakfast = "Mix Veg Paratha, Curd, Pickle, Kichidi, Sambar, Chutney, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Dhal, White Rice, Rasam, Appalam, Soya Biriyani, Paneer 65, Oil Brinjal, Onion Raitha, Ice Cream",
                snacks = "Veg Puff, Tea, Coffee, Milk",
                dinner = "Chapathi, Dhal Punjabi, White Rice, Sambar, Rasam, Loose Curd, Peas Pulao, Mixed Veg Gravy, Papaya, Milk, Coffee",
            ),
            row(14, 28,
                breakfast = "Poori, Potato Masala, Semiya Kichidi, Chutney, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Toor Dhal, Butter Milk, White Rice, Sambar, Rasam, Wheel Chips, Poriyal, Veg Fried Rice, Dragon Paneer",
                snacks = "Onion Pakoda, Tea, Coffee, Milk",
                dinner = "Roti, Dhal, Masala Uthappam, Tomato Chutney, Curd, White Rice, Sambar, Rasam, Seasonal Fruit, Milk, Coffee",
            ),
        )))),
        Mess("mens-non-veg", "Non-Veg Mess", "Men's hostel", listOf(decemberMenu(listOf(
            row(1, 15, 29,
                breakfast = "Kichidi, Sambar, Chutney, Podi Idly, Masala Omelette, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Palak Green Gram Dal, Bisibela Bath, White Rice, Rasam, Veg Kolhapuri, Curd, Potato Chips, Appalam",
                snacks = "Onion Samosa, Tea, Coffee, Milk",
                dinner = "Chapathi, Dhal, Veg Fried Rice With Fried Egg, Gobi Manchurian, White Rice, Sambar, Rasam, Butter Milk, Water Melon, Poriyal, Milk, Coffee",
            ),
            row(2, 16, 30,
                breakfast = "Pav Bhaji, Pongal, Sambar, Chutney, Vada, Boiled Egg, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Dhal, Chicken Chettinadu, White Rice, Radish Sambar, Rasam, Curd, Papad, Milk Peda",
                snacks = "Raw Banana Bajji, Tea, Coffee, Milk",
                dinner = "Phulka, Dhal, Aloo Capsicum Masala, White Rice, Sambar, Rasam, Veg Pulav, Poriyal, Loose Curd, Banana, Milk, Coffee",
            ),
            row(3, 17, 31,
                breakfast = "Set Dosa, Vada Curry, Groundnut Chutney, Poha Namkeen, Non Veg: Scrambled Egg, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Dhal Makhani, Veg Sabzi, White Rice, Veg Sambar, Rasam, Curd, Keerai Kuttu, Fryums",
                snacks = "Sweet Corn Chat, Tea, Coffee, Milk",
                dinner = "Poori, Chenna Masala, Jeera Rice, Poriyal, White Rice, Sambar, Rasam, Loose Curd, Seasonal Fruit, Milk, Coffee",
            ),
            row(4, 18,
                breakfast = "Mixed Veg Paratha, Curd, Rava Kitchadi, Chutney, Podimas, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Rajma Dhal, White Rice, Sambar, Rasam, Curd, Chicken 65, Mix Veg Gravy, Poriyal, Rice Papad, Bread Halwa",
                snacks = "Cake, Tea, Coffee, Milk",
                dinner = "Phulka, Dhal, Idly, Peanut Chutney, Dum Aloo, White Rice, Sambar, Rasam, Butter Milk, Banana, Milk, Coffee",
            ),
            row(5, 19,
                breakfast = "Masala Dosa, Sambar, Vadai, Red Chilli Chutney, Boiled Egg Masala, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Masoor Dhal, Green Peas Masala, White Rice, Rasam, Kadi Pakora, Sambar, Appalam",
                snacks = "Dahi Vada, Tea, Coffee, Milk",
                dinner = "Phulka, Dhal, Aloo Capsicum Masala, Dhal Fry, White Rice, Sambar, Rasam, Loose Curd, Mint Pulav, Papaya, Milk, Coffee",
            ),
            row(6, 20,
                breakfast = "Methi Poori, Chickpea Masala, Non Veg: Boiled Egg, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Dhal Fry, White Rice, Brinjal Gravy, Rasam, Fryums, Onion Raitha, Chicken Dum Biriyani, Ice Cream",
                snacks = "Sandwich, Tea, Coffee, Milk",
                dinner = "Phulka, Dhal, Veg Jalfrezi, Veg Pulav, White Rice, Sambar, Rasam, Loose Curd, Water Melon, Milk, Coffee",
            ),
            row(7, 21,
                breakfast = "Aloo Paratha, Curd, Vermicelli Upma, Coconut Chutney, Scrambled Egg, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Urad Dhal, White Rice, Rasam, Sambar, Cabbage Poriyal, Curd, Fryums, Egg Curry, Laddu",
                snacks = "White Channa Chat, Tea, Coffee, Milk",
                dinner = "Phulka, Dhal Rajma, Podi Dosa, Curd, Coriander Chutney, White Rice, Sambar, Rasam, Poriyal, Banana, Milk, Coffee",
            ),
            row(8, 22,
                breakfast = "Poha Namkeen, Idly, Sambar, Chutney, Non Veg: Boiled Egg, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Dhal Tadka, Bisibela Bath, Veg Jalfrezi, White Rice, Rasam, Curd, Green Gram Sprouts, Cube Potato Fry, Kheer",
                snacks = "Veg. Cutlet (2 Nos), Tea, Coffee, Milk",
                dinner = "Mix Dhal, Methi Chapathi, Gobi Manchurian, Veg Fried Rice With Fried Egg, White Rice, Sambar, Rasam, Loose Curd, Seasonal Fruit, Milk, Coffee",
            ),
            row(9, 23,
                breakfast = "Idly, Sambar, Chutney, Pav Bhaji, Non Veg: French Toast, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Dhal Makhani, Rasam, Curd, White Rice, Moore Kulambu, Pepper Chicken, Rice Papad, Dry Jamoon",
                snacks = "Cream Bun, Tea, Coffee, Milk",
                dinner = "Phulka, Mix Dhal, Veg Shahi Kurma, Tomato Rice, White Rice, Sambar, Rasam, Loose Curd, Papaya, Milk, Coffee",
            ),
            row(10, 24,
                breakfast = "Poha Namkeen, Onion Uthappam, Sambar, Peanut Chutney, Scrambled Egg, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Rajma Dal, Aloo Capsicum Masala, White Rice, Sambar, Rasam, Curd, Carrot Poriyal",
                snacks = "Paani Poori (5 Nos), Tea, Coffee, Milk",
                dinner = "Poori, Chenna Masala, White Rice, Sambar, Rasam, Chow Chow Kootu, Curd, Seasonal Fruit, Milk, Coffee",
            ),
            row(11, 25,
                breakfast = "Gobi Paratha, Curd, Pickle, Kitchadi, Coconut Chutney, Boiled Egg Masala, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Dhal, Gobi Masala, Chicken 65, White Rice, Sambar, Rasam, Curd, Appalam, Jamoon",
                snacks = "Masala Vada, Tea, Coffee, Milk",
                dinner = "Chapathi, Yellow Dhal, Sambar, Idly, White Rice, Peanut Chutney, Rasam, Loose Curd, Beet Root Poriyal, Banana, Milk, Coffee",
            ),
            row(12, 26,
                breakfast = "Masala Dosai, Sambar, Chutney, Boiled Egg, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Chapathi, Green Gram Dhal, Kadi Pakora, White Rice, Sambar, Rasam, Curd, Poriyal, Fryums",
                snacks = "Aloo Samosa, Rose Milk, Tea, Coffee, Milk",
                dinner = "Phulka, Dhal, Green Veg Sabzi, White Rice, Sambar, Rasam, Loose Curd, Mix Veg Poriyal, Seasonal Fruit, Milk, Coffee",
            ),
            row(13, 27,
                breakfast = "Mix Veg Paratha, Curd, Pickle, Kichidi, Sambar, Chutney, Non Veg: Egg Bhurji, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Dhal, White Rice, Rasam, Appalam, Onion Raitha, Oil Brinjal, Chicken Biriyani, Ice Cream",
                snacks = "Veg Puff, Tea, Coffee, Milk",
                dinner = "Chapathi, Dhal Punjabi, White Rice, Sambar, Rasam, Loose Curd, Peas Pulao, Mixed Veg Gravy, Papaya, Milk, Coffee",
            ),
            row(14, 28,
                breakfast = "Poori, Potato Masala, Semiya Kichidi, Chutney, French Toast, Bread, Butter, Jam, Tea, Coffee, Milk",
                lunch = "Phulka, Toor Dhal, Butter Milk, White Rice, Sambar, Rasam, Wheel Chips, Poriyal, Dragon Chicken, Veg Fry Rice, Laddu",
                snacks = "Onion Pakoda, Tea, Coffee, Milk",
                dinner = "Roti, Dhal, Masala Uthappam, Tomato Chutney, Curd, White Rice, Sambar, Rasam, Banana, Milk, Coffee",
            ),
        )))),
    )

    fun of(id: String): Mess = all.firstOrNull { it.id == id } ?: all.first()
}
