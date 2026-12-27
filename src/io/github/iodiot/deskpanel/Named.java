package io.github.iodiot.deskpanel;

import java.io.ByteArrayOutputStream;
import java.net.*;
import java.nio.charset.StandardCharsets;

/**
 * Finds a device on the Wi-Fi by its name, such as "iPhone.local". Android's own search waits for answers sent to
 * everybody, and those often don't reach a phone whose screen is off. A question from an ordinary port is answered to the asker.
 */
final class Named {
    /** The address, or null when nobody answers to the name within the time. */
    static String find(String name, int ms) {
        try (DatagramSocket s = new DatagramSocket()) {
            ByteArrayOutputStream q = new ByteArrayOutputStream();
            q.write(new byte[] {0x4d, 0x50, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0});
            for (String part : name.split("\\.")) { byte[] b = part.getBytes(StandardCharsets.UTF_8); q.write(b.length); q.write(b); }
            q.write(new byte[] {0, 0, 1, (byte) 0x80, 1});
            byte[] ask = q.toByteArray(), got = new byte[1500];
            long end = System.nanoTime() + ms * 1_000_000L;
            while (System.nanoTime() < end) {
                s.send(new DatagramPacket(ask, ask.length, InetAddress.getByName("224.0.0.251"), 5353));
                s.setSoTimeout(Math.min(700, ms));
                try {
                    DatagramPacket p = new DatagramPacket(got, got.length);
                    s.receive(p);
                    // Only the device itself answers for its name, so the sender is the address.
                    if (p.getLength() > 12 && (got[2] & 0x80) != 0 && got[7] > 0) return p.getAddress().getHostAddress();
                } catch (SocketTimeoutException again) { }
            }
        } catch (Exception ignored) { }
        return null;
    }
}
