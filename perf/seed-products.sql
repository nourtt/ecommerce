-- Adds 100,000 made-up products in 20 categories. Deterministic: every run gives the same rows.
-- For a throwaway database only.
begin;

insert into categories (name, slug)
select 'Aisle ' || n, 'aisle-' || n from generate_series(1, 20) n;

with words as (
    select array['Compact','Classic','Folding','Everyday','Heavy','Slim','Modern','Rustic','Quiet','Bright',
                 'Travel','Large','Small','Soft','Insulated','Stackable','Handmade','Recycled','Adjustable','Portable'] as adjective,
           array['Oak','Walnut','Steel','Linen','Canvas','Ceramic','Glass','Copper','Bamboo','Cotton',
                 'Leather','Wool','Enamel','Marble','Cork','Brass','Ash','Felt','Stone','Rattan'] as material,
           array['Lamp','Mug','Kettle','Chair','Shelf','Basket','Notebook','Bottle','Lantern','Clock',
                 'Tray','Blanket','Teapot','Stool','Planter','Backpack','Bowl','Vase','Cushion','Desk'] as noun,
           array['Easy to clean and made to last.','Ships flat and goes together in minutes.',
                 'A good fit for small rooms.','Made in small batches.','Comes with a two-year guarantee.'] as sentence
), rows as (
    select n, abs(hashint4(n)::bigint) as h1, abs(hashint4(n + 1000000)::bigint) as h2, abs(hashint4(n + 2000000)::bigint) as h3
    from generate_series(1, 100000) n
)
insert into products (name, slug, description, price, stock, active, category_id, created_at, version)
select w.adjective[h1 % 20 + 1] || ' ' || w.material[h2 % 20 + 1] || ' ' || w.noun[h3 % 20 + 1] || ' ' || n,
       'sample-' || n,
       w.sentence[h1 % 5 + 1] || ' ' || w.sentence[h2 % 5 + 1] || ' Item code ' || md5(n::text) || '.',
       ((h1 / 20) % 20000 + 100) / 100.0, (h2 / 400) % 200, (h3 / 20) % 20 <> 0,
       (select id from categories where slug = 'aisle-' || ((h2 / 20) % 20 + 1)),
       timestamptz '2026-01-01' + (h2 % 31536000) * interval '1 second', 0
from rows cross join words w;

commit;
analyze products;
analyze categories;
vacuum analyze products;
