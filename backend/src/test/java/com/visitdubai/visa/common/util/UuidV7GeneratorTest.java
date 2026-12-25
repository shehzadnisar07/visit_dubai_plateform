package com.visitdubai.visa.common.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

class UuidV7GeneratorTest {

	@Test
	void generatesValidRfc9562UuidVersion7WithEmbeddedTimestamp() {
		Instant before = Instant.now().minusMillis(1);
		UUID id = UuidV7Generator.next();
		Instant after = Instant.now().plusMillis(5);

		assertThat(id.version()).isEqualTo(7);
		assertThat(id.variant()).isEqualTo(2); // RFC 4122 / RFC 9562 variant

		Instant embedded = UuidV7Generator.extractTimestamp(id);
		assertThat(embedded).isBetween(before, after);
	}

	@Test
	void guaranteesStrictMonotonicOrderingWithinSameMillisecond() {
		UuidV7Generator.Sequence sequence = new UuidV7Generator.Sequence();
		long fixedEpochMs = 1_766_640_000_000L;
		int count = 5_000; // exceeds 12-bit counter (4096) to also test counter-overflow rollover

		List<String> generatedStrings = new ArrayList<>(count);
		Set<UUID> unique = new HashSet<>(count);

		UUID previous = null;
		for (int i = 0; i < count; i++) {
			UUID current = sequence.next(fixedEpochMs);
			assertThat(current.version()).isEqualTo(7);
			assertThat(current.variant()).isEqualTo(2);
			assertThat(unique.add(current)).isTrue();

			if (previous != null) {
				// Unsigned lexicographical string order matches big-endian BINARY(16) order in MySQL
				assertThat(current.toString()).isGreaterThan(previous.toString());
			}
			generatedStrings.add(current.toString());
			previous = current;
		}

		assertThat(generatedStrings).isSorted();
	}

	@Test
	void generatesUniqueUuidV7ValuesUnderConcurrency() throws Exception {
		int threads = 8;
		int perThread = 500;
		ExecutorService pool = Executors.newFixedThreadPool(threads);
		try {
			List<Callable<List<UUID>>> tasks = new ArrayList<>();
			for (int t = 0; t < threads; t++) {
				tasks.add(() -> {
					List<UUID> batch = new ArrayList<>(perThread);
					for (int i = 0; i < perThread; i++) {
						batch.add(UuidV7Generator.next());
					}
					return batch;
				});
			}

			Set<UUID> all = new HashSet<>(threads * perThread);
			for (Future<List<UUID>> future : pool.invokeAll(tasks)) {
				for (UUID uuid : future.get()) {
					assertThat(uuid.version()).isEqualTo(7);
					assertThat(uuid.variant()).isEqualTo(2);
					assertThat(all.add(uuid)).isTrue();
				}
			}
			assertThat(all).hasSize(threads * perThread);
		}
		finally {
			pool.shutdownNow();
		}
	}

	@Test
	void extractTimestampRejectsNonVersion7Uuids() {
		UUID v4 = UUID.randomUUID();
		assertThatThrownBy(() -> UuidV7Generator.extractTimestamp(v4))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("Expected UUID version 7");
	}

}
