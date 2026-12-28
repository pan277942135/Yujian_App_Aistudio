package com.yujian.ai.auth

import com.sun.net.httpserver.HttpServer
import com.yujian.ai.catches.CatchRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.net.InetSocketAddress
import java.io.File

class ApiResponseTest {
    @Test fun authenticatedRoutesRejectFailureBodiesAndSeparateProfileReadErrors() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val reply = java.util.concurrent.atomic.AtomicReference(200 to "{}")
        val seen = java.util.concurrent.CopyOnWriteArrayList<String>()
        server.createContext("/") { request ->
            seen.add(request.requestURI.path)
            request.requestBody.use { it.readBytes() }
            val (status, text) = if (request.requestURI.path.endsWith("/login"))
                200 to """{"access_token":"fixture"}""" else reply.get()
            val bytes = text.toByteArray()
            request.sendResponseHeaders(status, bytes.size.toLong())
            request.responseBody.use { it.write(bytes) }
        }
        server.start()
        val root = "http://127.0.0.1:${server.address.port}"
        val repo = CatchRepository(root)
        val source = File.createTempFile("fixture", ".jpg")
        try {
            source.writeBytes(byteArrayOf(7))
            for (status in listOf(400,401,403,404,409,422,429,500,503)) {
                reply.set(status to "unavailable")
                val error = runCatching { repo.listCatches("test") }.exceptionOrNull()
                assertEquals(status, (error as ApiException).statusCode)
                assertTrue(runCatching { repo.findByClientRecordId("test","item") }.isFailure)
            }
            reply.set(404 to """{"code":"CATCH_NOT_FOUND"}""")
            assertNull(repo.findByClientRecordId("test","item"))
            reply.set(200 to """{"code":409,"data":[]}""")
            assertTrue(runCatching { repo.listCatches("test") }.exceptionOrNull() is ApiException)
            reply.set(200 to """{"code":"00000","data":[]}""")
            assertEquals(emptyList<Any>(), repo.listCatches("test"))
            for (raw in listOf("""{"image_upload_id":"up"}""","""{"data":{"image_upload_id":"up"}}""")) {
                reply.set(200 to raw)
                assertEquals("up", repo.uploadImage("test", source).uploadId)
            }
            reply.set(200 to """{"code":409,"image_upload_id":"bad"}""")
            assertTrue(runCatching { repo.uploadImage("test", source) }.isFailure)
            reply.set(200 to "malformed")
            assertTrue(runCatching { repo.listCatches("test") }.isFailure)
            reply.set(401 to "expired")
            val auth = AuthRepository(root)
            val error = runCatching { auth.login("test", "fixture") }.exceptionOrNull()
            assertTrue(error is ProfileReadFailure)
            assertEquals("/api/v1/me", seen.last())
            assertFalse("/api/v1/users/me" in seen)
        } finally {
            source.delete()
            server.stop(0)
        }
    }
}
