package com.visitdubai.visa.common.util;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Generates RFC 9562 Version 7 (time-ordered) UUIDs with millisecond precision
 * and monotonic sub-millisecond ordering (Method 1: 12-bit counter in rand_a).
 *
 * <p>Layout (128 bits, big-endian RFC 4122 / 9562 byte order):
 * <ul>
 *   <li>Bits 0..47  (48 bits): Unix epoch timestamp in milliseconds</li>
 *   <li>Bits 48..51 (4 bits):  Version = 0b0111 (7)</li>
 *   <li>Bits 52..63 (12 bits): Monotonic counter seeded randomly per millisecond</li>
 *   <li>Bits 64..65 (2 bits):  Variant = 0b10 (RFC 4122 / 9562)</li>
 *   <li>Bits 66..127 (62 bits): Cryptographically random bits</li>
 * </ul>
 */
public final class UuidV7Generator {

	private static final Sequence DEFAULT_SEQUENCE = new Sequence();

	private UuidV7Generator() {
	}

	public static UUID next() {
		return DEFAULT_SEQUENCE.next(System.currentTimeMillis());
	}

	public static Instant extractTimestamp(UUID uuid) {
		Objects.requireNonNull(uuid, "uuid is required");
		if (uuid.version() != 7) {
			throw new IllegalArgumentException("Expected UUID version 7, got version " + uuid.version());
		}
		long epochMillis = uuid.getMostSignificantBits() >>> 16;
		return Instant.ofEpochMilli(epochMillis);
	}

	static final class Sequence {

		private static final int MAX_COUNTER = 0xFFF; // 12 bits (4095)

		private final SecureRandom secureRandom = new SecureRandom();
		private long lastTimestampMs = -1L;
		private int counter = 0;

		synchronized UUID next(long nowMs) {
			if (nowMs > lastTimestampMs) {
				lastTimestampMs = nowMs;
				// Seed in the lower 11 bits (0..2047) to leave headroom for rapid same-ms calls
				counter = secureRandom.nextInt(0x800);
			}
			else {
				counter++;
				if (counter > MAX_COUNTER) {
					lastTimestampMs++;
					counter = 0;
				}
			}

			long msb = ((lastTimestampMs & 0xFFFFFFFFFFFFL) << 16)
					| 0x7000L
					| (counter & 0xFFFL);

			long lsb = (secureRandom.nextLong() & 0x3FFFFFFFFFFFFFFFL)
					| 0x8000000000000000L;

			return new UUID(msb, lsb);
		}

	}

}
