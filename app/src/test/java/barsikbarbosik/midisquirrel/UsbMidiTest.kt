package barsikbarbosik.midisquirrel

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UsbMidiTest {
    private fun bytes(hex: String) =
        hex.trim().split(Regex("\\s+")).map { it.toInt(16).toByte() }.toByteArray()

    // raw descriptors as read from the real devices (device + configuration)
    private val mpkMini = bytes(
        "12 01 10 01 00 00 00 10 e8 09 7c 00 00 01 01 02 00 01 09 02 65 00 02 01 00 a0 32 " +
            "09 04 00 00 00 01 01 00 00 09 24 01 00 01 09 00 01 01 " +
            "09 04 01 00 02 01 03 00 00 07 24 01 00 01 41 00 06 24 02 01 01 00 06 24 02 02 02 00 " +
            "09 24 03 01 03 01 02 01 00 09 24 03 02 04 01 01 01 00 " +
            "09 05 01 02 40 00 00 00 00 05 25 01 01 01 09 05 81 02 40 00 00 00 00 05 25 01 01 03"
    )
    private val zoom = bytes(
        "12 01 10 01 00 00 00 40 86 16 01 02 00 01 01 02 00 01 09 02 65 00 02 01 00 80 fa " +
            "09 04 00 00 00 01 01 00 00 09 24 01 00 01 09 00 01 01 " +
            "09 04 01 00 02 01 03 00 00 07 24 01 00 01 25 00 06 24 02 01 0a 00 06 24 02 02 1e 00 " +
            "09 24 03 01 14 01 1e 01 00 09 24 03 02 28 01 0a 01 00 " +
            "09 05 03 02 40 00 00 00 00 05 25 01 01 0a 09 05 84 02 40 00 00 00 00 05 25 01 01 14"
    )

    @Test
    fun findsTheMidiInterfaceOfRealDevices() {
        assertEquals(
            UsbMidiInterface(1, 0, UsbEndpointInfo(0x81, 2, 64, 0), UsbEndpointInfo(0x01, 2, 64, 0)),
            UsbMidiDescriptors.find(mpkMini)
        )
        assertEquals(
            UsbMidiInterface(1, 0, UsbEndpointInfo(0x84, 2, 64, 0), UsbEndpointInfo(0x03, 2, 64, 0)),
            UsbMidiDescriptors.find(zoom)
        )
    }

    @Test
    fun noMidiInterfaceInOtherOrBrokenDescriptors() {
        // a mass storage device: interface class 8, two bulk endpoints
        assertNull(
            UsbMidiDescriptors.find(
                bytes("09 02 20 00 01 01 00 80 32 09 04 00 00 02 08 06 50 00 07 05 81 02 00 02 00")
            )
        )
        assertNull(UsbMidiDescriptors.find(ByteArray(0)))
        assertNull(UsbMidiDescriptors.find(bytes("00 04 01")))
        assertNull(UsbMidiDescriptors.find(zoom.copyOf(60))) // cut off before the endpoints
    }

    @Test
    fun decodesTheZoomsIdentityReply() {
        val read = bytes("04 f0 7e 00 04 06 02 52 04 66 00 01 04 00 31 2e 07 33 30 f7")
        assertArrayEquals(
            bytes("f0 7e 00 06 02 52 66 00 01 00 31 2e 33 30 f7"),
            UsbMidiPackets.decode(read, read.size, 1)
        )
    }

    @Test
    fun decodesOnlyTheBytesEachPacketCarries() {
        // note on, program change (2 bytes), clock (1 byte), zero padding
        val read = bytes("09 90 3c 64 0c c0 05 00 0f f8 00 00 00 00 00 00")
        assertArrayEquals(bytes("90 3c 64 c0 05 f8"), UsbMidiPackets.decode(read, read.size, 1))
        assertArrayEquals(bytes("90 3c 64"), UsbMidiPackets.decode(read, 7, 1)) // only whole packets
        assertEquals(0, UsbMidiPackets.decode(read, -1, 1).size)
    }

    @Test
    fun dropsAGarbageReadWhole() {
        // from the MPK mini's first read after opening; 0A .. looks like a cable 0 packet
        val read = bytes("28 59 28 a1 0a 02 0a b9 b6 49 d4 14")
        assertEquals(0, UsbMidiPackets.decode(read, read.size, 1).size)
    }

    @Test
    fun keepsTheFirstPortOfAMultiPortDevice() {
        val read = bytes("19 91 40 40 09 90 3c 64")
        assertArrayEquals(bytes("90 3c 64"), UsbMidiPackets.decode(read, read.size, 2))
    }

    @Test
    fun encodesChannelAndSystemMessages() {
        assertArrayEquals(bytes("09 90 3c 64"), UsbMidiPackets.encode(bytes("90 3c 64")))
        assertArrayEquals(bytes("0c c0 05 00"), UsbMidiPackets.encode(bytes("c0 05")))
        assertArrayEquals(bytes("0f f8 00 00"), UsbMidiPackets.encode(bytes("f8")))
        assertArrayEquals(bytes("05 f6 00 00"), UsbMidiPackets.encode(bytes("f6")))
        assertArrayEquals(bytes("02 f3 01 00 03 f2 01 02"), UsbMidiPackets.encode(bytes("f3 01 f2 01 02")))
    }

    @Test
    fun encodesSysExWithEachEnding() {
        assertArrayEquals(bytes("06 f0 f7 00"), UsbMidiPackets.encode(bytes("f0 f7")))
        assertArrayEquals(bytes("07 f0 01 f7"), UsbMidiPackets.encode(bytes("f0 01 f7")))
        assertArrayEquals(bytes("04 f0 01 02 05 f7 00 00"), UsbMidiPackets.encode(bytes("f0 01 02 f7")))
        assertArrayEquals(
            bytes("04 f0 7e 7f 07 06 01 f7"),
            UsbMidiPackets.encode(bytes("f0 7e 7f 06 01 f7"))
        )
    }

    @Test
    fun aBurstOfMessagesSurvivesTheRoundTrip() {
        val burst = panicBurst()
        val packets = UsbMidiPackets.encode(burst)
        assertArrayEquals(burst, UsbMidiPackets.decode(packets, packets.size, 1))
    }
}
