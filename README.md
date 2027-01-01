# Kiosk

An online store in Java 21 and Spring Boot 4.2: catalog, cart, checkout, customer accounts, orders and an admin area.

## Run it

```bash
./mvnw spring-boot:run
```

Open http://localhost:8080. This uses the `demo` profile: an embedded H2 database in `./data`, twelve sample
products and simulated card payments. The demo admin and customer sign-ins are in
[`application-demo.yml`](src/main/resources/application-demo.yml). Delete `./data` to start over.

Needs JDK 21 or newer. If `java -version` shows an older one, point `JAVA_HOME` at a newer JDK first.

## Test it

```bash
./mvnw test
```

The tests use an in-memory database. To run them against PostgreSQL, set `TEST_DATABASE_URL`, `TEST_DATABASE_USER`
and `TEST_DATABASE_PASSWORD` to an empty database.

## Where things are

| Package    | What it does                                                        |
|------------|---------------------------------------------------------------------|
| `catalog`  | Products, categories, search, stock                                 |
| `cart`     | Each visitor's own cart, kept in the database                       |
| `shared`   | Shared carts: members, join links, live updates                     |
| `order`    | Pricing, checkout, split payment, order status, cancellation        |
| `payment`  | `PaymentGateway` interface and the simulated version                |
| `account`  | Users, registration, sign-in                                        |
| `admin`    | Product, category and order management, photo uploads               |
| `web`      | Storefront pages                                                    |
| `config`   | Security, settings, first admin, demo data                          |

The database schema is in `src/main/resources/db/migration`, and PostgreSQL-only parts are in
`src/main/resources/db/vendor/postgresql`. Add a new file with the next free number across both folders for each
change; don't edit one that has already run. The search indexes need the `pg_trgm` extension, which ships with
PostgreSQL 13 and later.

Store name, currency, shipping fee and the free shipping threshold are under `store:` in `application.yml`.

## Shared carts

Several signed-in people fill one cart and each pay for what they added.

1. Someone starts a shared cart and sends the join link. Everyone's page updates live.
2. The organizer enters the address and chooses split payment. The stock is reserved and each person's part is
   fixed: their own items plus an even share of shipping.
3. The order is placed when the last part is paid. Anyone can also pay for someone else.
4. If someone hasn't paid within 30 minutes (`split-payment-window`), everyone is refunded, the stock goes back
   and the cart opens again.

Design choices:

- **Lines belong to people, not to the cart.** Nobody can overwrite someone else's quantity. The organizer can
  only remove other people's lines.
- **Edits and checkout take turns** by locking the cart row. Payments, cancellation and the deadline take turns by
  locking the order row, so nobody is charged twice or after a cancellation.
- **Live updates use server-sent events, not WebSockets,** because messages only go one way. They say "something
  changed" and carry no data; each page then fetches the cart with its own sign-in.
- **The cart's state comes from its latest order** instead of being stored separately, so the two can't disagree.

To try it alone, open http://localhost:8080 and http://127.0.0.1:8080. They keep separate sign-ins.

## How orders stay correct

- Stock is taken with one conditional update inside the order transaction, so concurrent checkouts can't oversell.
- Each checkout page carries a one-time token with a unique key, so a double click makes one order and one charge.
- The total the customer saw is compared with the current one. If a price changed, they are asked to confirm.
- Status changes lock the order, so a repeated cancellation refunds and restocks once.
- An admin's edit is refused if the product changed meanwhile, so it can't undo a sale.

## Search performance

Time to load a page with 100,000 products, median of 20 requests:

| Page                                     | Before  | After  |
|------------------------------------------|--------:|-------:|
| Search, 8 matches                        | 147 ms  | 11 ms  |
| Search, 255 matches                      | 283 ms  | 11 ms  |
| Search, 4,744 matches                    | 148 ms  | 12 ms  |
| Search, over half the catalog            | 151 ms  | 90 ms  |
| Search, no match                         | 168 ms  | 4 ms   |
| Search within a category                 | 24 ms   | 9 ms   |
| All products, newest first               | 56 ms   | 14 ms  |
| All products, by price                   | 138 ms  | 14 ms  |
| All products, by name                    | 133 ms  | 14 ms  |
| One category                             | 11 ms   | 9 ms   |
| All products, page 5,000                 | 129 ms  | 51 ms  |

Measured over HTTP on one MacBook Air, one request at a time, against PGlite (PostgreSQL compiled to WebAssembly).
A native server will give different times.

- **The problem:** `like '%text%'` can't use an ordinary index, so each search read the whole table, usually twice:
  once for the page and once for the count.
- **Indexes:** trigram indexes find text anywhere in a name or description. One index per sort order lets a
  listing read its first page directly.
- **Query:** with indexes alone, a search without matches stayed at about 160 ms in the database. PostgreSQL expected
  matches to be common and walked the whole catalog in sort order. Always collecting matches first fixed that but
  made very common words slower (249 ms). So search counts first, then picks the strategy that suits the count.
- **The cost:** the indexes take 32 to 46 MB per 100,000 products, and adding 10,000 products in bulk takes about
  0.7 s instead of 0.1 s. That's a good trade for a store, where products are read far more often than added.
- **What's left:** the exact count is now the slowest part of a broad search. Searches of one or two letters
  get little help from trigram indexes.

To repeat it, start the packaged app on an empty PostgreSQL database, then:

```bash
psql "$YOUR_TEST_DATABASE" -f perf/seed-products.sql
python3 perf/bench.py http://localhost:8080
```

## Deploy it

```bash
./mvnw package
java -jar target/store-0.1.0.jar
```

Without the `demo` profile the app expects PostgreSQL and these environment variables:

| Variable                                            | Purpose                                        |
|-----------------------------------------------------|------------------------------------------------|
| `DATABASE_URL`, `DATABASE_USER`, `DATABASE_PASSWORD`| PostgreSQL connection (JDBC URL)               |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD`                     | Creates the first admin if it doesn't exist    |
| `UPLOAD_DIR`                                        | Where product photos are kept                  |
| `PORT`                                              | Defaults to 8080                               |
| `COOKIE_SECURE`                                     | Defaults to `true`, which requires HTTPS       |
| `FORWARD_HEADERS`                                   | Set to `framework` behind a proxy that sets `X-Forwarded-*`, so join links use the public address |

### Before taking real orders

- **Card payments:** only cash on delivery is offered until you add a bean that implements `PaymentGateway`
  for your provider. `charge` runs inside the order transaction, so pass its idempotency key to the provider and
  reconcile charges against orders. Providers that redirect the customer or confirm by webhook need an extra
  "awaiting payment" step.
- **Email:** no order confirmations, email verification or password reset yet.
- **Sign-in:** there is no limit on failed attempts yet.
- **More than one server:** sign-ins live in server memory, and live cart updates only reach pages on the same
  server. Add Spring Session and a shared channel such as Redis or PostgreSQL `LISTEN/NOTIFY`, and put uploads on
  shared storage.
- **Refunds:** several refunds happen in one transaction when a split order is cancelled. If one fails, all are tried
  again, so the provider must treat a repeated refund as the same one.
- **Tax:** prices are treated as final. No tax is calculated.
