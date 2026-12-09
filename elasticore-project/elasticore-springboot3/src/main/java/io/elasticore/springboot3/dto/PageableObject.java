package io.elasticore.springboot3.dto;

import io.elasticore.springboot3.validation.BadRequestException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Interface for objects that support pagination functionality.
 *
 * This interface extends SortableObject to provide pagination capabilities
 * with page number and page size configuration for Spring Data queries.
 */
public interface PageableObject extends SortableObject {

    /**
     * Creates a Pageable instance using the current pagination and sorting configuration.
     * A negative page, an empty one or one larger than {@link #maxPageSize()} is the caller's mistake: a 400,
     * said by its code ({@code page.number-min}, {@code page.size-min}, {@code page.size-max}) in the request's
     * language. The numbers go as text, so a sentence says 1000 as written, never 1,000.
     *
     * @return Pageable instance with page number, page size, and optional sorting
     */
    default Pageable getPageable() {
        if (getPageNumber() < 0)
            throw new BadRequestException(
                    "page.number-min", "pageNumber must be 0 or more, not {0}", String.valueOf(getPageNumber()));
        if (getPageSize() < 1)
            throw new BadRequestException(
                    "page.size-min", "pageSize must be 1 or more, not {0}", String.valueOf(getPageSize()));
        if (getPageSize() > maxPageSize())
            throw new BadRequestException(
                    "page.size-max",
                    "pageSize must be at most {0}, not {1}",
                    String.valueOf(maxPageSize()),
                    String.valueOf(getPageSize()));
        Sort sort = getSort();
        if(sort!=null)
            return PageRequest.of(getPageNumber(), getPageSize(), getSort());
        else
            return PageRequest.of(getPageNumber(), getPageSize());
    }

    /**
     * The largest page a search answers. A 3.0 search DTO says it - 1000, or {@code @expose(maxPageSize=N)} in
     * the DSL, else the domain's {@code config: maxPageSize} in env.yml, never less than its own default page size;
     * a 2.x one says nothing and pages as it did.
     *
     * @return the largest page size {@link #getPageable()} accepts
     */
    default int maxPageSize() {
        return Integer.MAX_VALUE;
    }

    /**
     * Gets the page number (zero-based).
     *
     * @return the page number starting from 0
     */
    int getPageNumber();

    /**
     * Gets the number of items per page.
     *
     * @return the page size (number of items per page)
     */
    int getPageSize();
}
