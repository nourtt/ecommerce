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
| `cart`     | Session cart                                                        |
| `order`    | Pricing, checkout, order status, cancellation                       |
| `payment`  | `PaymentGateway` interface and the simulated version                |
| `account`  | Users, registration, sign-in                                        |
| `admin`    | Product, category and order management, photo uploads               |
| `web`      | Storefront pages                                                    |
| `config`   | Security, settings, first admin, demo data                          |

The database schema is in `src/main/resources/db/migration`. Add a new `V2__...sql` file for each change; don't
edit one that has already run.

Store name, currency, shipping fee and the free shipping threshold are under `store:` in `application.yml`.

## How orders stay correct

- Stock is taken with one conditional update inside the order transaction, so concurrent checkouts can't oversell.
- Each checkout page carries a one-time token with a unique key, so a double click makes one order and one charge.
- The total the customer saw is compared with the current one. If a price changed, they are asked to confirm.
- Status changes lock the order, so a repeated cancellation refunds and restocks once.
- An admin's edit is refused if the product changed meanwhile, so it can't undo a sale.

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

### Before taking real orders

- **Card payments:** only cash on delivery is offered until you add a bean that implements `PaymentGateway`
  for your provider. `charge` runs inside the order transaction, so pass its idempotency key to the provider and
  reconcile charges against orders. Providers that redirect the customer or confirm by webhook need an extra
  "awaiting payment" step.
- **Email:** no order confirmations, email verification or password reset yet.
- **Sign-in:** there is no limit on failed attempts yet.
- **More than one server:** carts and sign-ins live in server memory. Add Spring Session, and put uploads on shared
  storage.
- **Tax:** prices are treated as final. No tax is calculated.
