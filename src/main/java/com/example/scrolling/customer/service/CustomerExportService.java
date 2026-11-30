package com.example.scrolling.customer.service;

import com.example.scrolling.customer.dto.CustomerView;
import com.example.scrolling.customer.repository.CustomerRepository;
import java.io.IOException;
import java.io.OutputStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.KeysetScrollPosition;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.ScrollPosition;
import org.springframework.data.domain.Window;
import org.springframework.data.support.WindowIterator;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * Batch use case: walk a large result chunk by chunk. Deliberately not {@code @Transactional} and
 * based on a DTO projection, so no persistence context collects entities during the export. The
 * export is therefore not a consistent snapshot of the table.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CustomerExportService {

  private static final int CHUNK_SIZE = 20;

  private final CustomerRepository repository;
  private final JsonMapper jsonMapper;

  public void exportAsJsonLines(final String lastname, final OutputStream output)
      throws IOException {
    final var customers = iterateByLastname(lastname);
    final var exported = writeJsonLines(customers, output);
    log.debug("Exported {} customers", exported);
  }

  private WindowIterator<CustomerView> iterateByLastname(final String lastname) {
    return WindowIterator.<CustomerView>of(position -> fetchChunk(lastname, position))
        .startingAt(ScrollPosition.keyset());
  }

  // WindowIterator passes the general type; starting at keyset() keeps every position keyset.
  private Window<CustomerView> fetchChunk(final String lastname, final ScrollPosition position) {
    return repository.findKeysetByLastnameOrderByFirstname(
        lastname, (KeysetScrollPosition) position, Limit.of(CHUNK_SIZE));
  }

  private int writeJsonLines(
      final WindowIterator<CustomerView> customers, final OutputStream output) throws IOException {
    int count = 0;
    while (customers.hasNext()) {
      writeJsonLine(customers.next(), output);
      count++;
    }
    return count;
  }

  private void writeJsonLine(final CustomerView customer, final OutputStream output)
      throws IOException {
    output.write(jsonMapper.writeValueAsBytes(customer));
    output.write('\n');
  }
}
