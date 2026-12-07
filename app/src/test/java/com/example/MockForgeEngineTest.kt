package com.example

import com.example.engine.LocalMockHttpServer
import com.example.engine.OpenApiParser
import com.example.model.HttpMethod
import com.example.model.MockEndpoint
import com.example.model.ValidationStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MockForgeEngineTest {

    @Test
    fun localMockHttpServer_matchesExactAndParameterizedRoutes() {
        val endpoints = listOf(
            MockEndpoint(id = "e1", method = "GET", path = "/products", enabled = true),
            MockEndpoint(id = "e2", method = "GET", path = "/orders/{id}", enabled = true),
            MockEndpoint(id = "e3", method = "POST", path = "/orders", enabled = true)
        )
        val server = LocalMockHttpServer {}

        val exact = server.matchEndpoint("GET", "/api/v1/products", "/api/v1", endpoints)
        assertEquals("e1", exact?.id)

        val param = server.matchEndpoint("GET", "/api/v1/orders/ord_999", "/api/v1", endpoints)
        assertEquals("e2", param?.id)

        val post = server.matchEndpoint("POST", "/orders", "/api/v1", endpoints)
        assertEquals("e3", post?.id)

        val missing = server.matchEndpoint("DELETE", "/api/v1/orders/ord_999", "/api/v1", endpoints)
        assertNull(missing)
    }

    @Test
    fun enumParsing_fallsBackSafelyOnUnknownValues() {
        assertEquals(HttpMethod.POST, HttpMethod.fromString("post"))
        assertEquals(HttpMethod.GET, HttpMethod.fromString("UNKNOWN"))
        assertEquals(ValidationStatus.PASSED, ValidationStatus.fromString("passed"))
        assertEquals(ValidationStatus.SKIPPED, ValidationStatus.fromString("LEGACY"))
    }

    @Test
    fun openApiPresets_arePopulated() {
        assertTrue(OpenApiParser.presets.size >= 2)
        assertTrue(OpenApiParser.presets.all { it.specJson.contains("openapi") })
    }
}
