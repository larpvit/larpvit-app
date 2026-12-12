package me.larpvit.data

import me.larpvit.vtop.Campus

/** One number to ring: [dial] is what the phone dials; null for a campus-phone extension. */
data class Helpline(val name: String, val shown: String, val dial: String?, val note: String)

/**
 * Who to call, bundled so it works offline. Campus numbers are the ones each campus
 * publishes (vit.ac.in health services, chennai.vit.ac.in health centre, vitap.ac.in
 * healthcare, vitbhopal.ac.in contacts), checked December 2026; the national ones work anywhere.
 */
object Emergency {
    fun campus(c: Campus): List<Helpline> = when (c) {
        Campus.Vellore -> listOf(
            Helpline("Health centre", "0416 220 2000", "04162202000", "Round the clock, with ambulances. Also 0416 220 2217. 1st floor, A.L. Mudhaliar Block."),
            Helpline("From a campus phone", "2000 · 2238 · 2217", null, "Ambulance, on the intercom."),
            Helpline("First aid in the hostels", "2571 · 2744", null, "Men's G block 2571, ladies' E block 2744, on the intercom."),
        )
        Campus.Chennai -> listOf(
            Helpline("Health centre", "044 3993 1100", "04439931100", "Round the clock, with two ambulances. Near Academic Block 2."),
            Helpline("Campus office", "044 3993 1555", "04439931555", "The main line."),
        )
        Campus.Ap -> listOf(
            Helpline("Ambulance", "79979 65624", "7997965624", "The campus ambulance."),
            Helpline("Health centre", "0863 237 0905", "08632370905", "Open round the clock, with beds."),
        )
        Campus.Bhopal -> listOf(
            Helpline("Helpline", "07560 350913", "07560350913", "The university's helpline. Each hostel has a doctor and an ambulance on call."),
            Helpline("Reception", "07560 350900", "07560350900", "The main line. Also 350901 and 350902."),
        )
    }

    val national = listOf(
        Helpline("Emergency", "112", "112", "Police, fire or ambulance, anywhere in India."),
        Helpline("Ambulance", "108", "108", "Free, across India."),
        Helpline("Tele-MANAS", "14416", "14416", "Someone to talk to, free and private, any hour, in your language."),
    )
}
