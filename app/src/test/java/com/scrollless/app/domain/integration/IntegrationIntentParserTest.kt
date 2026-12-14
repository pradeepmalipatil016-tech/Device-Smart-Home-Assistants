package com.scrollless.app.domain.integration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class IntegrationIntentParserTest {
    private val parser = IntegrationIntentParser()

    @Test fun parsesWeatherCurrencyNasaAndBooks() {
        assertEquals(IntegrationCapability.WEATHER, parser.parse("weather in Delhi")!!.capability)
        val currency = parser.parse("convert 100 USD to INR")!!
        assertEquals("100", currency.parameters["amount"]); assertEquals("USD", currency.parameters["base"]); assertEquals("INR", currency.parameters["quote"])
        assertEquals("apod", parser.parse("show today's NASA astronomy picture")!!.operation)
        assertNotNull(parser.parse("find books about Java programming"))
    }

    @Test fun ignoresUnrelatedCommands() {
        assertEquals(null, parser.parse("turn on the flashlight"))
    }
}
