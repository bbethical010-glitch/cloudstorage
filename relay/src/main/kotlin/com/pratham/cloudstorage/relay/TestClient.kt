import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.Frame
import kotlinx.coroutines.runBlocking
import io.ktor.websocket.readText

fun main() = runBlocking {
    val client = HttpClient(OkHttp) {
        install(WebSockets)
    }
    
    println("Connecting to WS...")
    try {
        client.webSocket("ws://127.0.0.1:8787/agent/connect?shareCode=TEST12") {
            println("Connected!")
            send(Frame.Text("""{"type":"register","nodeId":"TEST12"}"""))
            println("Sent payload")
            for (frame in incoming) {
                if (frame is Frame.Text) {
                    println("Received: ${frame.readText()}")
                }
            }
        }
    } catch (e: Exception) {
        println("Error: ${e.message}")
    }
}
