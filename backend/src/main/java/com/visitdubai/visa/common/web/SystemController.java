package com.visitdubai.visa.common.web;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system")
public class SystemController {

	private final Clock clock;

	public SystemController(Clock clock) {
		this.clock = clock;
	}

	@GetMapping("/ping")
	public Map<String, Object> ping() {
		return Map.of(
				"status", "UP",
				"service", "visa-platform",
				"timestampUtc", Instant.now(clock).toString());
	}

}
