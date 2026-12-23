package cn.dianzaozao.zhuifen.core

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import javax.net.ServerSocketFactory
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.mockwebserver.MockWebServer

/**
 * 自带主机名的 127.0.0.1。`InetAddress.getHostName()` 在没有名字时会同步做反向 DNS，
 * 系统解析服务偶发卡住数秒。
 */
private val namedLoopback: InetAddress =
    InetAddress.getByAddress("127.0.0.1", byteArrayOf(127, 0, 0, 1))

/**
 * 启动不依赖系统 DNS 的 MockWebServer，单测统一由此创建。
 *
 * MockWebServer 4.12 每收到一个请求都会对连接的本机地址调用 `getHostName()`（`RecordedRequest`），
 * 反向 DNS 卡住时响应迟迟不发，客户端 5 秒超时，用例随机失败。这里让已接受的连接直接返回带名字的地址。
 * 地址用 [loopbackUrl] 取，`MockWebServer.url()` 同样会触发反向 DNS。
 */
internal fun startLoopbackMockWebServer(): MockWebServer = MockWebServer().apply {
    serverSocketFactory = LoopbackServerSocketFactory
    start(namedLoopback, 0)
}

internal fun MockWebServer.loopbackUrl(path: String): HttpUrl =
    checkNotNull("http://127.0.0.1:$port/".toHttpUrl().resolve(path)) { "无效路径：$path" }

private object LoopbackServerSocketFactory : ServerSocketFactory() {
    /** MockWebServer 只使用这个未绑定的重载，随后自行 bind。 */
    override fun createServerSocket(): ServerSocket = object : ServerSocket() {
        override fun accept(): Socket = LoopbackSocket().also { implAccept(it) }
    }

    override fun createServerSocket(port: Int): ServerSocket = throw UnsupportedOperationException()

    override fun createServerSocket(port: Int, backlog: Int): ServerSocket = throw UnsupportedOperationException()

    override fun createServerSocket(port: Int, backlog: Int, ifAddress: InetAddress?): ServerSocket =
        throw UnsupportedOperationException()
}

private class LoopbackSocket : Socket() {
    override fun getLocalAddress(): InetAddress = namedLoopback
}
