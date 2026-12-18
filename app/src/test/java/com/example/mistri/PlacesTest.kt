package com.example.mistri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlacesTest {
    // A trimmed answer in the Overpass API's JSON format.
    private val answer = """
        {"elements":[
          {"type":"node","id":1,"lat":13.0100,"lon":80.2000,"tags":{"shop":"hardware","name":"City Hardware","phone":"+91 44 1234 5678;+91 98 0000 0000"}},
          {"type":"way","id":2,"center":{"lat":13.0500,"lon":80.2500},"tags":{"shop":"trade","name":"Sri Murugan Bearings","addr:street":"Anna Salai","addr:city":"Chennai"}},
          {"type":"node","id":3,"lat":13.0010,"lon":80.2010,"tags":{"shop":"hardware"}},
          {"type":"node","id":1,"lat":13.0100,"lon":80.2000,"tags":{"shop":"hardware","name":"City Hardware"}}
        ]}
    """.trimIndent()

    @Test fun placesAreParsedAndTheDefectsPartsComeFirst() {
        val places = parseOverpass(answer, 13.0, 80.2, PlaceKind.PARTS, defectKeywords(Defect.BEARING))
        assertEquals(2, places.size) // unnamed and duplicate dropped
        assertEquals("Sri Murugan Bearings", places[0].name)
        assertTrue(places[0].matchesDefect)
        assertEquals("Anna Salai, Chennai", places[0].address)
        assertEquals("City Hardware", places[1].name)
        assertEquals("+91 44 1234 5678", places[1].phone)
        assertEquals(1.1, places[1].distanceKm!!, 0.05)
    }

    @Test fun withoutAMatchTheNearestComesFirst() {
        val places = parseOverpass(answer, 13.0, 80.2, PlaceKind.PARTS, listOf("pulley"))
        assertEquals("City Hardware", places[0].name)
    }

    @Test fun queryAsksForTheRightShopsAndNames() {
        val q = overpassQuery(13.0, 80.2, 10_000, PlaceKind.PARTS, listOf("bearing"))
        assertTrue("\"shop\"=\"hardware\"" in q)
        assertTrue("around:10000,13.0,80.2" in q)
        assertTrue("\"name\"~\"bearing\",i" in q)
        val m = overpassQuery(13.0, 80.2, 10_000, PlaceKind.MECHANIC)
        assertTrue("\"craft\"=\"electrician\"" in m)
        assertTrue("name\"~" !in m)
    }

    @Test fun distanceIsRoughlyRight() {
        // Chennai to Bengaluru, about 290 km in a straight line.
        assertEquals(290.0, distanceKm(13.0827, 80.2707, 12.9716, 77.5946), 10.0)
    }

    @Test fun everyDefectHasPartsWords() {
        for (d in Defect.entries) assertTrue(defectKeywords(d).isNotEmpty())
        assertEquals(listOf("bearing"), defectKeywords(Defect.BEARING))
    }

    @Test fun myListSurvivesSaving() {
        val list = listOf(
            newContact("Ravi Motors", "98400 00000", PlaceKind.MECHANIC, "rewinding", favourite = true),
            Place("Sri Murugan Bearings", PlaceKind.PARTS, 13.05, 80.25, null, "Anna Salai", 3.0).toContact(),
        )
        val back = contactsFromJson(contactsToJson(list))
        assertEquals(list, back)
        assertTrue(back[1].favourite)
    }

    @Test fun everyLanguageHasHelpWords() {
        for (lang in Lang.entries) {
            val w = helpWords(lang)
            for (t in HelpTab.entries) assertTrue(w.tabs(t).isNotBlank())
            for (p in HelpProblem.entries) assertTrue(w.problem(p).isNotBlank())
        }
    }
}
