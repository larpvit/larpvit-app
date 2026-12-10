package me.larpvit.map

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

class IndoorTest {
    private val index = Indoor.parseIndex(
        """{"note":"x","buildings":[
          {"id":"sjt","name":"Silver Jubilee Tower","short":"SJT","floors":["G","1","2"],"places":[["G14","G","Classroom"],["201","2","Classroom"],["210","2","Cabin"]]},
          {"id":"tt","name":"Technology Tower","short":"TT","floors":["G","1"],"places":[["015","G",null],["112","1",null]]},
          {"id":"prp","name":"PRP","short":"PRP","floors":["3"],"places":[["327","3",null,"prp-a"]]}]}""",
    )

    // Two rooms either side of an L-shaped corridor, plus one with no door.
    private val floor = Indoor.parseBuilding(
        """{"id":"sjt","name":"Silver Jubilee Tower","short":"SJT","floors":[{"level":2,"label":"2",
          "rooms":[{"id":"201","name":"Classroom","poly":[[[[0,0],[2,0],[2,2],[0,2],[0,0]]]]},
                   {"id":"210","name":"Cabin","poly":[[[[8,8],[10,8],[10,10],[8,10],[8,8]]]]},
                   {"id":"299","name":"Utility","poly":[[[[20,20],[21,20],[21,21],[20,21]]]]}],
          "walls":[{"h":3,"poly":[[[[0,0],[10,0],[10,10],[0,10]]]]}],
          "doors":[{"to":"201","at":[2,3]},{"to":"210","at":[7,9]}],
          "paths":[[[2,3],[5,3]],[[5,3],[5,9]],[[5,9],[7,9]]]}]}""",
    ).floors.single()

    @Test
    fun venuesFindTheirBuildingFloorAndRoom() {
        assertEquals(IndoorSpot("sjt", "SJT", "2", "201"), Indoor.find(index, "SJT-201"))
        assertEquals(IndoorSpot("sjt", "SJT", "G", "G14"), Indoor.find(index, "SJT G14"))
        assertEquals(IndoorSpot("tt", "TT", "G", "015"), Indoor.find(index, "TT15"))
        assertEquals(IndoorSpot("prp", "PRP", "3", "327"), Indoor.find(index, "PRP 327"))
        assertNull(Indoor.find(index, "MB-210"))
        assertNull(Indoor.find(index, "SJT-999"))
    }

    @Test
    fun roomsAndOutlinesParse() {
        assertEquals(listOf("201", "210", "299"), floor.rooms.map { it.id })
        assertEquals(Pt(1.0, 1.0), floor.room("201")!!.centre)
        assertEquals(1, floor.walls.size)
        assertEquals(2, floor.doors.size)
    }

    @Test
    fun theRouteFollowsTheCorridorDoorToDoor() {
        val walk = Indoor.route(floor, "201", "210")!!
        assertEquals(Pt(2.0, 3.0), walk.first())
        assertEquals(Pt(7.0, 9.0), walk.last())
        assertTrue(Pt(5.0, 3.0) in walk && Pt(5.0, 9.0) in walk)
        assertNull(Indoor.route(floor, "201", "299"))
    }
}
