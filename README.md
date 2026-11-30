# Spring Data Scrolling Demo

A small REST application that shows offset scrolling, keyset scrolling, `Page` and `Slice` on the
same data, so you can compare their code, their responses and their SQL.

Stack: Java 25, Spring Boot 4.2.0 (Spring Data 2026.1.0), Maven, Lombok, H2 in memory.

- [What is scrolling](#what-is-scrolling)
- [Run it](#run-it)
- [Try the APIs](#try-the-apis)
- [How keyset scrolling works](#how-keyset-scrolling-works)
- [Dynamic filters with the fluent API](#dynamic-filters-with-the-fluent-api)
- [Which one should I use](#which-one-should-i-use)
- [Code walkthrough](#code-walkthrough)
- [Pitfall: one method for both position types](#pitfall-one-method-for-both-position-types)
- [Behaviour proven by tests](#behaviour-proven-by-tests)
- [Design choices](#design-choices)
- [Limits of this demo](#limits-of-this-demo)

## What is scrolling

A large result should not be loaded in one go. Scrolling reads it in chunks. It needs three things:
a **stable sort**, a **limit**, and a **position** that says where the next chunk starts.

| Type | Meaning | Used here in |
|---|---|---|
| `Window<T>` | One chunk. `getContent()` returns the rows, `hasNext()` tells whether more exist, `positionAt(i)` returns the position of row `i` | Repository, services |
| `ScrollPosition` | Where to continue. Rows start **after** it | Creating positions, export |
| `OffsetScrollPosition` | A position expressed as a row number | `/offset` |
| `KeysetScrollPosition` | A position expressed as the sort values of one row | `/keyset`, cursor, export |
| `WindowIterator<T>` | Fetches window after window and returns one row at a time | `/export` |

There are two kinds of position:

- **Offset:** "skip the first N rows". Simple. The database still has to read past the skipped rows,
  so deep positions usually cost more.
- **Keyset:** "give me the rows that sort after this one". It filters instead of skipping. With a
  matching index this can be much cheaper, but see [Limits of this demo](#limits-of-this-demo).

## Run it

You need JDK 25 and Maven. No database server or Docker is needed.

In an IDE, enable annotation processing so that Lombok-generated code is recognised.

Build and run all tests:

```powershell
mvn clean verify
```

Start the application:

```powershell
mvn spring-boot:run
```

It listens on port 8080. Stop it with `Ctrl+C`. SQL is printed to the console, so call an endpoint
and read the query it produced.

Sample data from `data.sql`: 95 customers named `Doe`, sharing only five first names, and 10 named
`Smith`. The repeated first names show why a unique tie-breaker is needed.

## Try the APIs

All endpoints are `GET` under `http://localhost:8080/api/customers`.

| Endpoint | Style | Parameters | How to get the next chunk |
|---|---|---|---|
| `/keyset` | Keyset `Window` | `lastname`, `cursor`, `size` | Send `nextCursor` back as `cursor` |
| `/search` | Keyset `Window` with an optional filter | `lastname`, `firstnamePrefix`, `cursor`, `size` | Send `nextCursor` back as `cursor`, with the same filters |
| `/offset` | Offset `Window` | `lastname`, `after`, `size` | Send `nextAfter` back as `after` |
| `/page` | `Page` | `lastname`, `page`, `size` | Increase `page` while `hasNext` is true |
| `/slice` | `Slice` | `lastname`, `page`, `size` | Increase `page` while `hasNext` is true |
| `/export` | `WindowIterator` | `lastname` | Not needed: returns every matching row |

| Parameter | Rule |
|---|---|
| `lastname` | Required, not blank, at most 100 characters. Exact match |
| `size` | 1 to 100, default 10 |
| `firstnamePrefix` | Optional, only for `/search`, at most 100 characters. Case-sensitive plain text |
| `cursor` | Optional. Leave it out for the first chunk. At most 4096 characters |
| `after` | Optional, 0 to 100000. Leave it out for the first chunk |
| `page` | 0 to 1000, default 0. The first page is 0 |

### Keyset

First chunk: `/keyset?lastname=Doe&size=2`

```json
{"items":[{"id":5,"firstname":"Alice","lastname":"Doe"},{"id":10,"firstname":"Alice","lastname":"Doe"}],"nextCursor":"eyJsYXN0bmFtZSI6IkRvZSIsImZpcnN0bmFtZSI6IkFsaWNlIiwiaWQiOjEwfQ"}
```

Next chunk:
`/keyset?lastname=Doe&size=2&cursor=eyJsYXN0bmFtZSI6IkRvZSIsImZpcnN0bmFtZSI6IkFsaWNlIiwiaWQiOjEwfQ`

```json
{"items":[{"id":15,"firstname":"Alice","lastname":"Doe"},{"id":20,"firstname":"Alice","lastname":"Doe"}],"nextCursor":"eyJsYXN0bmFtZSI6IkRvZSIsImZpcnN0bmFtZSI6IkFsaWNlIiwiaWQiOjIwfQ"}
```

When `nextCursor` is `null`, there are no more rows.

This PowerShell loop follows the cursor to the end. It prints `40 rows`, `40 rows`, `15 rows`:

```powershell
$url = "http://localhost:8080/api/customers/keyset?lastname=Doe&size=40"
$cursor = $null
do {
  $result = Invoke-RestMethod $(if ($cursor) { "$url&cursor=$cursor" } else { $url })
  "$($result.items.Count) rows"
  $cursor = $result.nextCursor
} while ($cursor)
```

### Offset

`/offset?lastname=Doe&size=2&after=9`

```json
{"items":[{"id":55,"firstname":"Alice","lastname":"Doe"},{"id":60,"firstname":"Alice","lastname":"Doe"}],"nextAfter":11}
```

`after` is the zero-based position of the last row you already have. `after=9` therefore starts at
the 11th row. Leaving `after` out starts at the first row, while `after=0` starts at the second.

### Page

`/page?lastname=Doe&size=2`

```json
{"items":[{"id":5,"firstname":"Alice","lastname":"Doe"},{"id":10,"firstname":"Alice","lastname":"Doe"}],"page":0,"totalElements":95,"totalPages":48,"hasNext":true}
```

### Slice

`/slice?lastname=Doe&size=2`

```json
{"items":[{"id":5,"firstname":"Alice","lastname":"Doe"},{"id":10,"firstname":"Alice","lastname":"Doe"}],"page":0,"hasNext":true}
```

### Export

`/export?lastname=Doe` returns one JSON object per line (`application/x-ndjson`), 95 lines here.

### Errors

Invalid input returns HTTP 400 with a problem detail body. For a bad cursor:

```json
{"detail":"Invalid cursor","status":400,"title":"Bad Request"}
```

For a parameter outside its rule, `detail` describes the failure, for example `Validation failure`.

## How keyset scrolling works

The query sorts by `firstname`. Many rows share a first name, so Spring adds the primary key `id`
to the sort. For the first chunk there is nothing to filter on:

```sql
select ... from customer where lastname=?
order by firstname,id fetch first ? rows only
```

Suppose the last row of that chunk is `Alice` with `id` 10. The next query asks for the rows that
sort after it: a later first name, or the same first name and a larger `id`.

```sql
select ... from customer where lastname=? and (firstname>? or firstname=? and id>?)
order by firstname,id fetch first ? rows only
```

The round trip through the API:

1. No cursor: `CursorCodec` returns `ScrollPosition.keyset()`, the starting position.
2. The repository returns a `Window`.
3. If `hasNext()` is true, the service takes `positionAt(size - 1)`, the position of the last row.
4. `CursorCodec` stores its keys (`firstname`, `id`) plus the `lastname` filter as Base64 JSON.
5. The client sends that text back. `CursorCodec` validates it and builds
   `ScrollPosition.forward(keys)`.

To learn whether more rows exist, `Window` and `Slice` fetch one row more than you asked for.

The sort columns are `NOT NULL`, which keyset scrolling requires. The index
`(lastname, firstname, id)` follows the filter column, the sort column and the tie-breaker.

### Offset, Page and Slice SQL

After the first chunk, these queries skip rows with `offset ? rows`. `Page` also needs the total, so
it runs `select count(...)`. Spring skips that count when the fetched rows already reveal the total,
for example a first page that is not full.

For offset scrolling, `Page` and `Slice`, **you** must add a unique tie-breaker such as `id` to the
sort. Without it, rows with equal values have no guaranteed order between requests.

## Dynamic filters with the fluent API

A derived method name fixes its filters. `/search` builds them at runtime instead:

```java
repository.findBy(
    CustomerSpecifications.matching(filter),
    query ->
        query
            .sortBy(Sort.by(Customer::getFirstname))
            .limit(size)
            .as(CustomerView.class)
            .scroll(position));
```

- The repository extends `JpaSpecificationExecutor<Customer>`, which provides `findBy`. It also
  adds that interface's other methods, including delete and update, to the repository.
- `CustomerSpecifications` combines predicates. Without `firstnamePrefix`, that part is
  `Specification.unrestricted()`.
- `%` and `_` in the prefix are escaped, so they are matched as plain characters.
- With a keyset position, Spring adds `id` to the sort here too.
- The cursor stores both filters. Using it with a different `lastname` or `firstnamePrefix` gets 400.

Example: `/search?lastname=Doe&firstnamePrefix=B&size=2` returns the `Bob` rows with `id` 1 and 6,
plus a cursor. The generated SQL contains the filters and, from the second chunk, the keyset
condition.

### Type-safe sort properties

Spring Data 4.1 added sorting by method reference:

```java
Sort.by(Customer::getFirstname, Customer::getId)
```

A misspelled or renamed getter then fails at compile time. It does not remove every string: the
`Specification` predicates and the keyset keys in `CursorCodec` still name properties as text.
`Sort.TypedSort` is deprecated since 4.1, so this project does not use it.

### Reactive repositories

Spring Data's reactive fluent query also has `scroll(...)`, returning `Mono<Window<T>>`. This demo
uses blocking JPA and does not show or test it.

## Which one should I use

| You need | Use | Total count | Jump to page N |
|---|---|---|---|
| Numbered pages and totals, for example an admin table | `Page` | Yes | Yes |
| Next and previous only | `Slice` | No | Yes, by number |
| A `Window` API over row numbers | Offset `Window` | No | Only by row position |
| "Load more", feeds, batch jobs, exports over large data | Keyset `Window` | No | No |

Keyset needs a stable sort on non-null columns. An offset `Window` is not faster than `Slice`: both
skip rows.

## Code walkthrough

Everything is under `com.example.scrolling.customer`:

| Package | Classes | Job |
|---|---|---|
| `controller` | `CustomerController` | REST endpoints and input validation |
| `service` | `CustomerQueryService`, `CustomerExportService` | Query use cases and the export |
| `repository` | `CustomerRepository`, `CustomerSpecifications` | Query methods and dynamic predicates |
| `repository.entity` | `Customer` | JPA entity |
| `dto` | `CustomerView`, `CustomerFilter` and four result records | Projection, filter and API responses |
| `cursor` | `CursorCodec` | Keyset position to client token and back |
| `exception` | `InvalidCursorException` | HTTP 400 for a bad cursor |

Suggested reading order: `CustomerRepository`, `CustomerQueryService`, `CursorCodec`,
`CustomerExportService`, then the tests.

### Repository methods

| Method | Returns | Shows |
|---|---|---|
| `findFirst10ByLastnameOrderByFirstname` | `Window<Customer>` | Static limit. Used by tests only |
| `findKeysetByLastnameOrderByFirstname` | `Window<CustomerView>` | Keyset, limit chosen per request |
| `findOffsetByLastnameOrderByFirstnameAscIdAsc` | `Window<CustomerView>` | Offset, explicit `id` tie-breaker |
| `findPageByLastname` | `Page<CustomerView>` | Pagination with totals |
| `findSliceByLastname` | `Slice<CustomerView>` | Pagination without totals |
| `findBy(spec, query)`, from `JpaSpecificationExecutor` | `Window<CustomerView>` | Fluent keyset scrolling with dynamic filters |

`CustomerView` is a DTO projection. A keyset query needs every sort property in the result,
including `id`.

### Export with WindowIterator

```java
WindowIterator.<CustomerView>of(position -> fetchChunk(lastname, position))
    .startingAt(ScrollPosition.keyset());
```

The iterator calls `fetchChunk` whenever it runs out of rows. The chunk size is 20, so the 95 `Doe`
rows take five queries. Rows are written to the response as they are read. Because the export uses
a DTO projection and no surrounding transaction, entities do not pile up in a persistence context.
The export is **not** a consistent snapshot. A real service should also set an asynchronous request
timeout that suits long exports.

### Backward scrolling

A keyset position can also scroll backward. The rows still come back in normal order:

```java
final var backward = ((KeysetScrollPosition) second.positionAt(0)).backward();
```

Only the repository test `testBackwardKeysetReturnsPreviousWindow` shows this. The REST API scrolls
forward only.

## Pitfall: one method for both position types

With Spring Data JPA **4.2.0**, do not call one derived method declared as
`find...(…, ScrollPosition position)` with both offset and keyset positions.

What we observed: after an offset call, later keyset calls on that method ran **without the keyset
filter and without the `id` tie-breaker**, so they returned the first window again. No exception was
thrown. In our first run, a test that followed windows to the end never finished.

Likely cause, from reading `PartTreeJpaQuery.QueryPreparer.createCreator` and
`PartTreeQueryCache` in the 4.2.0 sources: the cache is read before the position type is checked,
and the cache key holds only the sort and which arguments are non-null. Offset queries are cached;
keyset queries are not. We have not confirmed this by changing the library.

What this project does: one method per position type, with the parameter typed
`KeysetScrollPosition` or `OffsetScrollPosition`. This is a workaround in the application; the
library is unchanged. The test `testKeysetAdvancesAfterOffsetQuery` checks it.

The fluent API did not show this problem: `testFluentKeysetAdvancesAfterOffsetCall` passes one
offset position and then keyset positions through the same code.

Reproducer: `SharedScrollPositionReproducerTest`, using the test-only
`SharedPositionCustomerRepository`. It first shows keyset advancing, then makes one offset call,
then shows keyset no longer advancing. It asserts the faulty behaviour, so if it fails after an
upgrade, check whether the separate methods are still needed.

```powershell
mvn test "-Dtest=SharedScrollPositionReproducerTest"
```

This is not confirmed as a bug by the Spring team. We tested only 4.2.0 with H2, using a DTO
projection and a `Limit` parameter. The `main` and `4.2.x` branches had the same `createCreator`
code when checked on 2026-12-01. Our searches did not show a matching report, and none has been
filed from this project.

## Behaviour proven by tests

| Behaviour | Test |
|---|---|
| Spring adds `id` to a keyset sort | `testKeysetPositionContainsSortKeyAndId` |
| `offset()` includes the first row; `offset(0)` starts after it | `testInitialOffsetDiffersFromOffsetZero` |
| Keyset does not repeat rows after an insert before the cursor | `testKeysetDoesNotRepeatRowsAfterInsert` |
| Offset does repeat a row in that case | `testOffsetRepeatsRowAfterInsert` |
| Keyset never visits a row inserted before the cursor | `testKeysetSkipsRowInsertedBeforeCursor` |
| Keyset can repeat a row whose sort value changes | `testKeysetRepeatsRowWhenSortValueChanges` |
| Backward scrolling keeps normal row order | `testBackwardKeysetReturnsPreviousWindow` |
| A typed sort equals the string sort | `testTypedSortEqualsStringSort` |
| Fluent keyset scrolling adds `id` | `testFluentKeysetAddsId` |
| Fluent keyset still advances after a fluent offset call | `testFluentKeysetAdvancesAfterOffsetCall` |

Keyset scrolling does not solve every concurrent change. It is not a snapshot. If a sort value
changes during scrolling, a row can appear twice, or be missed if it moves from after the cursor to
before it.

`CustomerControllerTest` covers the endpoints: following the cursor to the end, the export, and
rejection of invalid cursors, parameters and lengths.

## Design choices

- **Cursor content:** Base64 JSON with `lastname`, `firstname`, `id` and, for a filtered search,
  `firstnamePrefix`. JSON types, name length and a positive `id` are checked. A cursor sent with
  different filters gets 400.
- **Cursor security:** it is not signed or encrypted. A client can edit it, including its
  `lastname`, and so choose another start position. The query filter always comes from the request.
  Add an HMAC if edits must be detected, and never trust permission or tenant data from a cursor.
  The names are readable by anyone who sees the URL, for example in access logs.
- **Request limits:** the values were chosen for this demo. The offset endpoint can return a
  `nextAfter` above its own limit on very large data; use keyset scrolling for that.
- **Java 25:** `main` is declared without `public`, which needs Java 25 or later.

## Limits of this demo

- No authentication or authorization.
- H2 only. Nothing here measures performance.
- The keyset filter uses `OR`. An index does not guarantee that deep chunks cost the same as the
  first one. For example, PostgreSQL may use only the `lastname` part of the index to find the start
  and then filter the remaining rows. Check your own data with `EXPLAIN (ANALYZE, BUFFERS)`.
- `schema.sql` and `data.sql` are for the demo. Use a migration tool in a real project.

## References

- [Scrolling](https://docs.spring.io/spring-data/commons/reference/4.2/repositories/scrolling.html)
- [Query method details](https://docs.spring.io/spring-data/commons/reference/4.2/repositories/query-methods-details.html)
- [Specifications](https://docs.spring.io/spring-data/jpa/reference/4.2/jpa/specifications.html)
- [Database initialization](https://docs.spring.io/spring-boot/4.2/how-to/data-initialization.html)
