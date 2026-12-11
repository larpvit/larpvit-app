package me.larpvit.data

import org.junit.Assert.assertEquals
import org.junit.Test

class CodesTest {
    @Test fun codes() {
        mapOf(
            "Operating Systems" to "OS",
            "Computer Science" to "CS",
            "Data Structures and Algorithms" to "DSA",
            "Structured and Object-Oriented Programming" to "SOOP",
            "Discrete Mathematics and Linear Algebra" to "DMLA",
            "Engineering Physics" to "EP",
            "Engineering Physics Lab" to "EP",
            "Technical English" to "TE",
            "Applied Sciences" to "AS",
            "Calculus" to "CAL",
            "Programming Basics" to "PB",
        ).forEach { (name, code) -> assertEquals(name, code, suggestCode(name)) }
    }
}
