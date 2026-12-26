# Elasticsearch product search

## Local setup

Start the separate Elasticsearch 8.13.4 Docker infrastructure. ProductCatalogService
continues to use MySQL as the source of truth. Add the following properties to
your existing private .env file (keep your current DB and gateway values):

    ELASTICSEARCH_URL=http://localhost:9200
    ELASTICSEARCH_USERNAME=<your catalog user>
    ELASTICSEARCH_PASSWORD=<your catalog password>

Use the Elasticsearch administrator account only to provision a dedicated
catalog user. In Postman, use Basic Auth with that administrator and create
a role using PUT http://localhost:9200/_security/role/product_catalog:

    {"indices":[{"names":["products"],"privileges":["create_index","manage","read","write"]}]}

Create a user with POST http://localhost:9200/_security/user/product_catalog
and a private strong password:

    {"password":"<private password>","roles":["product_catalog"]}

Use the new user's credentials in .env. Do not commit or share actual
credentials. No gateway route exposes Elasticsearch itself.

## Initialize and test

Use Kong at http://localhost:8000. The existing verified admin session cookies
and CSRF header are needed for every mutation including rebuild. A normal
user receives 403 and a missing session receives 401.

1. POST /products/search/reindex with an admin session and no request body.
   Expect HTTP 200 with {"indexedCount":N}. Existing non-deleted MySQL
   products are projected. Run with product writes paused. Index rebuilding
   temporarily removes search availability and does not delete MySQL data.
2. GET /products/search?keyword=wirless
   Expect 200 and matching wireless products if present. Search title,
   brand and description are boosted 3, 2 and 1, respectively.
3. GET /products/search?brand=JBL&minPrice=100&maxPrice=5000&sort=priceAsc&page=0&size=20
   Expect filtered summaries and pagination metadata. Brand matches are
   case-sensitive and categoryId is a single category UUID. Sorting values
   are relevance, priceAsc, priceDesc, nameAsc, nameDesc, brandAsc, brandDesc.
   Pagination starts at zero and size is limited to 100; requests exceeding
   the default 10,000 hit window return 400.
4. Create or update a synthetic product through the existing admin product
   endpoints. Search for it after Elasticsearch's normal refresh interval.
   GET /products/{id} still returns comprehensive details from MySQL.
5. DELETE /products/{id} with admin credentials. Confirm the MySQL product
   row remains with state DELETED, the details endpoint returns 404, and
   the product disappears from browse, batch and search responses after refresh.
   Rebuild again and confirm the deleted product does not reappear.
6. Stop Elasticsearch, then create or update a synthetic product. The
   MySQL mutation must succeed, while search must return 503 and indexing
   failures must be logged. Start Elasticsearch and rebuild to repair the
   projection. A failed rebuild may leave search incomplete until retried.
7. Verify malformed category UUID, negative price, reversed price range,
   invalid sort, size 101 and negative page return 400. Search with no
   matches returns 200 with an empty products array.

The existing catalog uses a BigDecimal price but does not explicitly declare
the JPA column scale. Before release, run SHOW COLUMNS FROM product LIKE 'price';
and SELECT COUNT(*) FROM product WHERE state IS NULL; against your MySQL schema.
The search mapping deliberately uses double for numeric filtering/sorting until
the deployed scale is verified; this uses floating-point comparison, while
the Java DTO and authoritative MySQL price retain BigDecimal. If prices have
exactly two decimal places, a later explicit scaled_float mapping with scale
100 can be considered and requires an index rebuild. Existing product states
should be populated (normally ACTIVE); SQL state-not-equal queries exclude
legacy NULL states as well as DELETED.

Internal events run synchronously after commit. They do not provide a durable
queue, automatic retry, or strict ordering for concurrent writes. A crash,
indexing error, or out-of-order concurrent mutation can leave stale documents
until an admin rebuild. Manual rebuild reads the small catalog into memory;
no bulk paging or zero-downtime alias migration is introduced.

## Unit tests

Run the targeted broker/database-independent tests from the service directory:

    mvnw.cmd -Dtest=CategoryBrowsingTest,ProductSearchTest,ProductIndexingTest,ProductSoftDeletionTest test

The existing ProductCatalogApplicationTests context smoke test requires the
usual MySQL configuration and gateway secret. The targeted tests do not
prove live Elasticsearch mappings, real transaction behavior, Kong routing,
or MySQL persistence. Complete the runtime checks above before merging.
