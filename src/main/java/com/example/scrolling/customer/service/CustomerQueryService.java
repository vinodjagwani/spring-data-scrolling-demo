package com.example.scrolling.customer.service;

import com.example.scrolling.customer.cursor.CursorCodec;
import com.example.scrolling.customer.dto.CustomerFilter;
import com.example.scrolling.customer.dto.CustomerView;
import com.example.scrolling.customer.dto.KeysetResult;
import com.example.scrolling.customer.dto.OffsetResult;
import com.example.scrolling.customer.dto.PageResult;
import com.example.scrolling.customer.dto.SliceResult;
import com.example.scrolling.customer.repository.CustomerRepository;
import com.example.scrolling.customer.repository.CustomerSpecifications;
import com.example.scrolling.customer.repository.entity.Customer;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.KeysetScrollPosition;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.OffsetScrollPosition;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.ScrollPosition;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Window;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CustomerQueryService {

  private final CustomerRepository repository;
  private final CursorCodec cursorCodec;

  public KeysetResult findByKeyset(
      final String lastname, final @Nullable String cursor, final int size) {
    final var filter = CustomerFilter.byLastname(lastname);
    final var position = cursorCodec.decode(cursor, filter);
    final var window = fetchKeysetWindow(lastname, position, size);
    return toKeysetResult(window, filter);
  }

  public KeysetResult search(
      final CustomerFilter filter, final @Nullable String cursor, final int size) {
    final var position = cursorCodec.decode(cursor, filter);
    final var window = fetchMatchingWindow(filter, position, size);
    return toKeysetResult(window, filter);
  }

  public OffsetResult findByOffset(
      final String lastname, final @Nullable Long after, final int size) {
    final var position = toOffsetPosition(after);
    final var window = fetchOffsetWindow(lastname, position, size);
    return toOffsetResult(window);
  }

  public PageResult findPage(final String lastname, final int page, final int size) {
    final var result = repository.findPageByLastname(lastname, buildPageRequest(page, size));
    return toPageResult(result);
  }

  public SliceResult findSlice(final String lastname, final int page, final int size) {
    final var result = repository.findSliceByLastname(lastname, buildPageRequest(page, size));
    return toSliceResult(result);
  }

  private Window<CustomerView> fetchKeysetWindow(
      final String lastname, final KeysetScrollPosition position, final int size) {
    return repository.findKeysetByLastnameOrderByFirstname(lastname, position, Limit.of(size));
  }

  // Fluent API: no derived method name. Spring adds the id tie-breaker to this keyset sort too.
  private Window<CustomerView> fetchMatchingWindow(
      final CustomerFilter filter, final KeysetScrollPosition position, final int size) {
    return repository.findBy(
        CustomerSpecifications.matching(filter),
        query ->
            query
                .sortBy(Sort.by(Customer::getFirstname))
                .limit(size)
                .as(CustomerView.class)
                .scroll(position));
  }

  private Window<CustomerView> fetchOffsetWindow(
      final String lastname, final OffsetScrollPosition position, final int size) {
    return repository.findOffsetByLastnameOrderByFirstnameAscIdAsc(
        lastname, position, Limit.of(size));
  }

  private KeysetResult toKeysetResult(
      final Window<CustomerView> window, final CustomerFilter filter) {
    return new KeysetResult(window.getContent(), nextCursor(window, filter));
  }

  private @Nullable String nextCursor(
      final Window<CustomerView> window, final CustomerFilter filter) {
    if (!window.hasNext()) {
      return null;
    }
    final var position = (KeysetScrollPosition) window.positionAt(window.size() - 1);
    return cursorCodec.encode(position, filter);
  }

  // offset() means "from the start"; offset(n) means "after the row at zero-based position n".
  private OffsetScrollPosition toOffsetPosition(final @Nullable Long after) {
    return after == null ? ScrollPosition.offset() : ScrollPosition.offset(after);
  }

  private OffsetResult toOffsetResult(final Window<CustomerView> window) {
    return new OffsetResult(window.getContent(), nextAfter(window));
  }

  private @Nullable Long nextAfter(final Window<CustomerView> window) {
    if (!window.hasNext()) {
      return null;
    }
    return ((OffsetScrollPosition) window.positionAt(window.size() - 1)).getOffset();
  }

  // Unlike keyset scrolling, Pageable does not add the id tie-breaker for you.
  private Pageable buildPageRequest(final int page, final int size) {
    return PageRequest.of(page, size, Sort.by(Customer::getFirstname, Customer::getId));
  }

  private PageResult toPageResult(final Page<CustomerView> page) {
    return new PageResult(
        page.getContent(),
        page.getNumber(),
        page.getTotalElements(),
        page.getTotalPages(),
        page.hasNext());
  }

  private SliceResult toSliceResult(final Slice<CustomerView> slice) {
    return new SliceResult(slice.getContent(), slice.getNumber(), slice.hasNext());
  }
}
