package com.frederikberg.mailverdict.kit.fixtures

import com.frederikberg.mailverdict.contract.ContractJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import java.util.Base64

/**
 * Answers requests from canned JSON instead of the network, so a screen can be rendered and a
 * store exercised without a server. The same instance serves unit tests and the app's fixture mode.
 *
 * [routes] maps `"METHOD /path"` to the response body. A key may also name one query parameter,
 * `"METHOD /path?name=value"`, which wins over the bare path when the request carries it. A body written as
 * a `data:` URL (`data:image/png;base64,...`) is answered as its bytes with its type, for the routes that
 * serve pictures. An unknown route answers 404 with a JSON body, which is what an unmocked request to the
 * real server looks like. A question asked in a body
 * (a search, a list) has its fields matched the same way.
 */
class FixtureInterceptor(
    private val routes: Map<String, String>,
) : Interceptor {
    /** One request as it went out: its `"METHOD /path"`, its content type and its body. */
    class Recorded(
        val key: String,
        val contentType: String?,
        val body: ByteArray,
    )

    private val seen = mutableListOf<Recorded>()

    /** Every `"METHOD /path"` this interceptor was asked for, oldest first. */
    val requests: List<String>
        get() = synchronized(seen) { seen.map { it.key } }

    /** Every request with its body, oldest first. */
    val recorded: List<Recorded>
        get() = synchronized(seen) { seen.toList() }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val key = "${request.method} ${request.url.encodedPath}"
        val body = request.body?.let { Buffer().also(it::writeTo).readByteArray() } ?: ByteArray(0)
        synchronized(seen) { seen += Recorded(key, request.body?.contentType()?.toString(), body) }

        val named =
            request.url.queryParameterNames.map { it to request.url.queryParameter(it) } + askedFor(key, body)
        val answer = named.firstNotNullOfOrNull { (name, value) -> routes["$key?$name=$value"] } ?: routes[key]
        return Response
            .Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(if (answer == null) 404 else 200)
            .message(if (answer == null) "Not Found" else "OK")
            .body(answer?.let(::bodyOf) ?: NOT_FOUND_BODY.toResponseBody(JSON))
            .build()
    }

    /** The fields of a question asked in a JSON body count like query parameters. */
    private fun askedFor(
        key: String,
        body: ByteArray,
    ): List<Pair<String, String?>> {
        if (QUESTIONS.none(key::endsWith) || body.isEmpty()) return emptyList()
        return ContractJson.parseToJsonElement(body.decodeToString()).jsonObject.flatMap { (name, value) ->
            val values = value as? JsonArray ?: listOf(value)
            values.map { name to it.jsonPrimitive.contentOrNull }
        }
    }

    private fun bodyOf(answer: String): ResponseBody {
        if (!answer.startsWith(DATA)) return answer.toResponseBody(JSON)
        val type = answer.substring(DATA.length).substringBefore(';')
        return Base64.getDecoder().decode(answer.substringAfter(",")).toResponseBody(type.toMediaType())
    }

    private companion object {
        val JSON = "application/json".toMediaType()
        const val NOT_FOUND_BODY = """{"detail":"Not Found"}"""
        const val DATA = "data:"
        val QUESTIONS = listOf("/search", "/list", "/resolve", "/unified/mails")
    }
}
