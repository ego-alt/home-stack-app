package com.homestack.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AlertsTest {
    @Test fun theDashboardsAnswerBecomesAlerts() {
        val json = """{"latest": 7, "notes": [
            {"id": 7, "app": "situation", "title": "US strikes Cuba", "body": "Cuba · 4 outlets", "url": "/situation/#story-1", "tag": "situation-story-1", "sent_at": "x"},
            {"id": 6, "app": "dashboard", "title": "A test", "body": "", "url": "/settings", "tag": null, "sent_at": "x"}]}"""
        val (latest, alerts) = parseAlerts(json)
        assertEquals(7L, latest)
        assertEquals(Alert(7, "situation", "US strikes Cuba", "Cuba · 4 outlets", "/situation/#story-1", "situation-story-1"), alerts[0])
        assertEquals(null, alerts[1].tag)
        assertEquals(StackApp.Situation, Stack.owner("/situation/"))
    }

    @Test fun theFirstAnswerHasNothingToShow() {
        assertEquals(0L to emptyList<Alert>(), parseAlerts("""{"latest": 0, "notes": []}"""))
    }
}
