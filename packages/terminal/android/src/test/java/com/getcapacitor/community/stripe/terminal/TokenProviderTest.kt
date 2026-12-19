package com.getcapacitor.community.stripe.terminal

import android.content.Context
import com.android.volley.NetworkResponse
import com.android.volley.TimeoutError
import com.android.volley.VolleyError
import com.getcapacitor.PluginCall
import com.getcapacitor.community.stripe.terminal.models.EventNotifier
import com.stripe.stripeterminal.external.callable.ConnectionTokenCallback
import com.stripe.stripeterminal.external.models.ConnectionTokenException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

class TokenProviderTest {
    private class Result : ConnectionTokenCallback {
        val tokens = mutableListOf<String>()
        val failures = mutableListOf<ConnectionTokenException>()

        override fun onSuccess(token: String) {
            tokens.add(token)
        }

        override fun onFailure(e: ConnectionTokenException) {
            failures.add(e)
        }
    }

    @Test
    fun httpAndNetworkErrorsFailOnceWithoutThrowing() {
        val errors = listOf(
            VolleyError(NetworkResponse(401, byteArrayOf(), false, 0, emptyList())),
            VolleyError(NetworkResponse(500, byteArrayOf(), false, 0, emptyList())),
            TimeoutError()
        )
        for (error in errors) {
            val result = Result()
            TokenResponse(result).onErrorResponse(error)
            assertSame(error, result.failures.single().cause)
            assertEquals(0, result.tokens.size)
        }
    }

    @Test
    fun invalidResponsesFailOnceWithoutThrowing() {
        for (body in listOf("invalid", "{}", """{"secret":null}""", """{"secret":42}""", """{"secret":" "}""")) {
            val result = Result()
            TokenResponse(result).onResponse(body)
            assertEquals(1, result.failures.size)
            assertEquals(0, result.tokens.size)
        }
    }

    @Test
    fun validResponseSucceedsOnce() {
        val result = Result()
        TokenResponse(result).onResponse("""{"secret":"test-token"}""")
        assertEquals(listOf("test-token"), result.tokens)
        assertEquals(0, result.failures.size)
    }

    private val context = mock(Context::class.java).also {
        `when`(it.applicationContext).thenReturn(it)
    }
    private val events = mutableListOf<String>()

    private fun terminal(received: MutableList<String> = events) = StripeTerminal(
        { context }, { error("Unexpected activity access") },
        EventNotifier { name, _, _ -> received.add(name) }, "test"
    )

    private fun call(key: String, value: String): PluginCall {
        val call = mock(PluginCall::class.java)
        `when`(call.getString(key, "")).thenReturn(value)
        return call
    }

    @Test
    fun repeatedInitializationPreservesSdkRequests() {
        val terminal = terminal()
        val options = call("tokenProviderEndpoint", "")
        val sdkProvider = terminal.bindTokenProvider(options)
        val first = Result()
        sdkProvider.fetchConnectionToken(first)
        terminal.bindTokenProvider(options)
        val second = Result()
        sdkProvider.fetchConnectionToken(second)

        val one = call("token", "one")
        terminal.setConnectionToken(one)
        verify(one).resolve()
        assertEquals(listOf("one"), first.tokens)
        terminal.setConnectionToken(call("token", "two"))
        assertEquals(listOf("two"), second.tokens)
        assertEquals(List(2) { "terminalRequestedConnectionToken" }, events)
    }

    @Test
    fun recreatedPluginReceivesNewEventsAndCanAnswerTheSdk() {
        val original = terminal()
        val sdkProvider = original.bindTokenProvider(call("tokenProviderEndpoint", "https://example.invalid/token"))
        val newEvents = mutableListOf<String>()
        val recreated = terminal(newEvents)
        assertSame(sdkProvider, recreated.bindTokenProvider(call("tokenProviderEndpoint", "")))

        val result = Result()
        sdkProvider.fetchConnectionToken(result)
        assertEquals(emptyList<String>(), events)
        assertEquals(listOf("terminalRequestedConnectionToken"), newEvents)
        recreated.setConnectionToken(call("token", "new"))
        assertEquals(listOf("new"), result.tokens)
    }

    @Test
    fun replacingPluginFailsOldRequestsAndRejectsLateReplies() {
        val original = terminal()
        val options = call("tokenProviderEndpoint", "")
        val sdkProvider = original.bindTokenProvider(options)
        val oldRequest = Result()
        sdkProvider.fetchConnectionToken(oldRequest)

        val replacement = terminal()
        replacement.bindTokenProvider(options)
        val newRequest = Result()
        sdkProvider.fetchConnectionToken(newRequest)
        val late = call("token", "old")
        original.setConnectionToken(late)
        verify(late).reject("Stripe Terminal do not pending fetchConnectionToken")
        replacement.setConnectionToken(call("token", "new"))

        assertEquals(1, oldRequest.failures.size)
        assertEquals(0, oldRequest.tokens.size)
        assertEquals(listOf("new"), newRequest.tokens)
    }

    @Test
    fun emptyTokenFailsPendingRequestAndExtraReplyIsRejected() {
        val terminal = terminal()
        val result = Result()
        terminal.bindTokenProvider(call("tokenProviderEndpoint", "")).fetchConnectionToken(result)
        val empty = call("token", "")
        terminal.setConnectionToken(empty)
        verify(empty).reject("Missing `token` is empty")
        val extra = call("token", "extra")
        terminal.setConnectionToken(extra)
        verify(extra).reject("Stripe Terminal do not pending fetchConnectionToken")
        assertEquals(1, result.failures.size)
        assertEquals(0, result.tokens.size)
    }
}
