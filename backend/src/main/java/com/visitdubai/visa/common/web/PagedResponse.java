package com.visitdubai.visa.common.web;

import java.util.List;
import org.springframework.data.domain.Page;

public record PagedResponse<T>(
		List<T> items,
		int page,
		int size,
		long totalElements,
		int totalPages,
		boolean hasNext) {

	public static <T> PagedResponse<T> from(Page<T> springPage) {
		return new PagedResponse<>(
				springPage.getContent(),
				springPage.getNumber(),
				springPage.getSize(),
				springPage.getTotalElements(),
				springPage.getTotalPages(),
				springPage.hasNext());
	}

}
