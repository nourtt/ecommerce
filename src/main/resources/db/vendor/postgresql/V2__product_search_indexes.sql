-- PostgreSQL only: H2, used for the demo, has neither trigram nor partial indexes.

-- Lets "like '%text%'" use an index. An ordinary index only helps when the start of the value is known.
create extension if not exists pg_trgm;
create index idx_products_name_trgm on products using gin (lower(name) gin_trgm_ops) where active;
create index idx_products_description_trgm on products using gin (lower(description) gin_trgm_ops) where active;

-- One per sort order, so a listing reads its first page straight from the index instead of sorting every product.
create index idx_products_newest on products (created_at desc, id desc) where active;
create index idx_products_price on products (price, id desc) where active;
create index idx_products_name on products (name, id desc) where active;

-- Replaced by idx_products_newest.
drop index idx_products_active_created;
