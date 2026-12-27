package com.homestack.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StackTest {
    private val stack = "https://pi.example.ts.net:8443"

    @Test fun eachAppHasItsPath() {
        assertEquals("https://pi.example.ts.net:8443/music/", Stack.url(stack, StackApp.Tapes))
        assertEquals("https://pi.example.ts.net:8443/", Stack.url("$stack/", StackApp.Dashboard))
    }

    @Test fun theDashboardComesFirstThenTheAppsByName() {
        val names = StackApp.entries.map { it.label }
        assertEquals(listOf("Dashboard") + (names - "Dashboard").sorted(), names)
    }

    @Test fun onlyTheStacksPagesOpen() {
        assertEquals("$stack/admin/monitor", Stack.page(stack, "/admin/monitor"))
        assertNull(Stack.page(stack, "@example.com/"))
        assertNull(Stack.page("https://pi.example.ts.net", ".example.com/"))
    }

    @Test fun everyPageHasItsApp() {
        assertEquals(StackApp.Tapes, Stack.owner("/music/"))
        assertEquals(StackApp.Tapes, Stack.owner("/music"))
        assertEquals(StackApp.Library, Stack.owner("/library/read/x"))
        assertEquals(StackApp.Dashboard, Stack.owner("/admin/deploy"))
        assertEquals(StackApp.Dashboard, Stack.owner("/login"))
    }

    @Test fun addressesAreTidied() {
        assertEquals(stack, Stack.normalize(" pi.example.ts.net:8443/ "))
        assertEquals("http://192.168.8.194", Stack.normalize("http://192.168.8.194/"))
    }

    @Test fun onlyTheStacksLinksStay() {
        assertTrue(Stack.isStack(stack, "https://PI.example.ts.net:8443/library/read/x"))
        assertFalse(Stack.isStack(stack, "https://pi.example.ts.net/library/"))
        assertFalse(Stack.isStack(stack, "https://en.wikipedia.org/wiki/Tide"))
        assertFalse(Stack.isStack(stack, "mailto:someone@example.com"))
    }

    @Test fun pageColoursAreRead() {
        assertEquals(0xFF141210.toInt(), parseCssColor("rgb(20, 18, 16)"))
        assertEquals(0xFFF6F4EF.toInt(), parseCssColor("\"#f6f4ef\"".trim('"')))
        assertEquals(0xFFFFFFFF.toInt(), parseCssColor("#fff"))
        assertNull(parseCssColor("rgba(0, 0, 0, 0)"))
        assertNull(parseCssColor("transparent"))
    }
}
