package app.tether.link

import app.tether.core.WifiLink
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class WifiTransportTest {
    @Test
    fun loopbackExchangesBytesConfiguresSocketAndReleasesOnce() {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            val client = Socket(InetAddress.getLoopbackAddress(), server.localPort)
            val accepted = server.accept()
            val releases = AtomicInteger(0)
            val transport = WifiTransport(accepted) { releases.incrementAndGet() }

            assertTrue(accepted.tcpNoDelay)
            assertEquals(WifiLink.SO_TIMEOUT_MS, accepted.soTimeout)

            val received = ByteArray(4)
            var rxCount = 0
            val rxLatch = CountDownLatch(1)
            val closedLatch = CountDownLatch(1)
            transport.start(
                onBytes = { buf, len ->
                    val copy = minOf(len, received.size - rxCount)
                    System.arraycopy(buf, 0, received, rxCount, copy)
                    rxCount += copy
                    if (rxCount == received.size) rxLatch.countDown()
                },
                onClosed = { closedLatch.countDown() },
            )

            val toServer = byteArrayOf(1, 2, 3, 4)
            client.getOutputStream().write(toServer)
            client.getOutputStream().flush()
            assertTrue("expected bytes from client", rxLatch.await(3, TimeUnit.SECONDS))
            assertArrayEquals(toServer, received)

            val toClient = byteArrayOf(9, 8, 7, 6)
            transport.write(toClient)
            val reply = ByteArray(4)
            var off = 0
            while (off < reply.size) {
                val n = client.getInputStream().read(reply, off, reply.size - off)
                assertTrue(n > 0)
                off += n
            }
            assertArrayEquals(toClient, reply)

            transport.close()
            transport.close()
            assertTrue("expected onClosed", closedLatch.await(3, TimeUnit.SECONDS))
            assertEquals(1, releases.get())
            client.close()
        }
    }
}
