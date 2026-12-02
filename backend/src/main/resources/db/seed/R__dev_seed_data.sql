-- Development-only sample data, loaded only when the "dev" profile is active.
-- "R__" = repeatable migration: Flyway re-runs it whenever this file's checksum changes,
-- so every statement must be safe to run more than once.

INSERT INTO users (display_name, email) VALUES
    ('Asha Seller',  'asha@biddly.dev'),
    ('Rohan Bidder', 'rohan@biddly.dev'),
    ('Meera Bidder', 'meera@biddly.dev')
ON CONFLICT ((lower(email))) DO NOTHING;

-- Challenge 11b: the demo users can sign in with the password "biddly-demo".
-- A known demo password for fake local accounts, never used outside the dev profile.
UPDATE users SET password_hash = '$2a$10$fHxZO5tDTUbETKIiPv32k.kJuPKJCSjaDr4kxvIU95zgTlpiSnzci'
WHERE lower(email) IN ('asha@biddly.dev', 'rohan@biddly.dev', 'meera@biddly.dev') AND password_hash IS NULL;

-- Challenge 11e: the demo users are approved sellers, so they can create auctions straight away.
UPDATE users SET seller_status = 'APPROVED'
WHERE lower(email) IN ('asha@biddly.dev', 'rohan@biddly.dev', 'meera@biddly.dev') AND seller_status = 'NONE';

INSERT INTO auctions (seller_id, category_id, title, description, cover_image_url,
                      starting_price, current_price, minimum_increment,
                      start_time, end_time, status)
SELECT u.id, c.id, s.title, s.description, s.cover_image_url,
       s.starting_price, s.starting_price, s.minimum_increment,
       now() - interval '1 hour', now() + s.duration, s.status
FROM (VALUES
    ('Vintage Leica M3 Camera',        'collectibles', 'Fully serviced 1956 rangefinder with original leather case.', 'https://picsum.photos/seed/leica/800/600',     45000.00, 1000.00, interval '2 days',    'ACTIVE'),
    ('Sony WH-1000XM5 Headphones',     'electronics',  'Sealed box, Indian warranty valid for 12 months.',           'https://picsum.photos/seed/headphones/800/600', 18000.00,  500.00, interval '5 hours',   'ACTIVE'),
    ('Hand-painted Madhubani Canvas',  'art',          'Original 24x36 inch canvas by a Bihar folk artist.',         'https://picsum.photos/seed/madhubani/800/600',   8500.00,  250.00, interval '3 days',    'ACTIVE'),
    ('Signed Cricket Bat',             'sports',       'English willow bat signed by the 2011 World Cup squad.',     'https://picsum.photos/seed/cricket/800/600',    60000.00, 2000.00, interval '40 minutes','ACTIVE'),
    ('Teak Wood Coffee Table',         'home-living',  'Solid Burma teak, hand-finished, 4 ft x 2 ft.',              'https://picsum.photos/seed/teak/800/600',       22000.00,  500.00, interval '1 day',     'ACTIVE'),
    ('Banarasi Silk Saree',            'fashion',      'Pure katan silk with real zari border.',                     'https://picsum.photos/seed/saree/800/600',      15000.00,  500.00, interval '6 days',    'DRAFT')
) AS s(title, category_slug, description, cover_image_url, starting_price, minimum_increment, duration, status)
JOIN categories c ON c.slug = s.category_slug
JOIN users u ON lower(u.email) = 'asha@biddly.dev'
WHERE NOT EXISTS (SELECT 1 FROM auctions);

-- January 2027 showcase: 10 auctions live from the moment this runs (start_time NULL below = an hour ago), ending on
-- different days, and 8 scheduled to start on different days. Each is added once, by title, so this also fills a
-- database that already has auctions. Times are India Standard Time. The scheduler starts and closes them on time.
INSERT INTO auctions (seller_id, category_id, title, description, cover_image_url,
                      starting_price, current_price, minimum_increment,
                      start_time, end_time, status)
SELECT u.id, c.id, s.title, s.description, 'https://picsum.photos/seed/' || s.image_seed || '/800/600',
       s.starting_price, s.starting_price, s.minimum_increment,
       COALESCE(s.start_time, now() - interval '1 hour'), s.end_time, s.status
FROM (VALUES
    ('HMT Janata Wristwatch, 1978',        'collectibles', 'asha',  'Hand-wound HMT Janata, serviced in 2025, original dial and strap.',        'hmt-watch',     6500.00,  250.00, NULL::timestamptz,                 timestamptz '2027-01-03 21:00+05:30', 'ACTIVE'),
    ('MacBook Air M3, 16 GB',              'electronics',  'rohan', '13-inch, 512 GB, 41 battery cycles, with box and charger.',                'macbook',      78000.00, 1000.00, NULL,                              timestamptz '2027-01-05 21:00+05:30', 'ACTIVE'),
    ('Tanjore Painting of Krishna',        'art',          'meera', '22-carat gold foil on wood, 18x24 inches, from Thanjavur.',                'tanjore',      32000.00, 1000.00, NULL,                              timestamptz '2027-01-07 20:00+05:30', 'ACTIVE'),
    ('Yonex Astrox 99 Pro Racquet',        'sports',       'asha',  'Unstrung, 4U G5, used for one season.',                                   'badminton',     9500.00,  250.00, NULL,                              timestamptz '2027-01-09 19:00+05:30', 'ACTIVE'),
    ('Brass Diya Set of 12',               'home-living',  'rohan', 'Hand-cast in Moradabad, polished, 4 inches each.',                         'diya',          3200.00,  100.00, NULL,                              timestamptz '2027-01-11 21:00+05:30', 'ACTIVE'),
    ('Pashmina Shawl, Kani Weave',         'fashion',      'meera', 'GI-tagged Kashmiri pashmina with hand-woven kani pattern.',               'pashmina',     24000.00,  500.00, NULL,                              timestamptz '2027-01-14 21:00+05:30', 'ACTIVE'),
    ('First-day Cover Set, 1947',          'collectibles', 'rohan', 'Independence-year first-day covers, all three, in an archival sleeve.',    'stamps',       15000.00,  500.00, NULL,                              timestamptz '2027-01-17 20:00+05:30', 'ACTIVE'),
    ('Canon EOS R6 Mark II Body',          'electronics',  'meera', '12,000 shutter count, two batteries, Indian warranty until 2027.',         'canon',       145000.00, 2000.00, NULL,                              timestamptz '2027-01-20 21:00+05:30', 'ACTIVE'),
    ('Warli Art on Canvas',                'art',          'asha',  'Original 30x40 inch Warli painting by a Dahanu artist.',                  'warli',         7800.00,  250.00, NULL,                              timestamptz '2027-01-24 19:00+05:30', 'ACTIVE'),
    ('Royal Enfield Leather Riding Jacket','fashion',      'rohan', 'Size L, CE level 2 armour, worn twice.',                                   'jacket',       11000.00,  500.00, NULL,                              timestamptz '2027-01-28 21:00+05:30', 'ACTIVE'),
    ('Kashmiri Walnut Wood Chess Set',     'home-living',  'meera', 'Hand-carved board and pieces, 16 inches, felt-lined box.',                 'chess',        12500.00,  500.00, timestamptz '2027-01-02 10:00+05:30', timestamptz '2027-01-06 21:00+05:30', 'SCHEDULED'),
    ('Sachin Tendulkar Signed Jersey',     'sports',       'asha',  'Signed Mumbai Indians jersey, framed, with certificate.',                  'jersey',       90000.00, 2000.00, timestamptz '2027-01-04 10:00+05:30', timestamptz '2027-01-10 21:00+05:30', 'SCHEDULED'),
    ('Mysore Silk Saree',                  'fashion',      'rohan', 'Pure crepe silk with gold zari pallu, unworn.',                           'mysore-silk',  18000.00,  500.00, timestamptz '2027-01-06 10:00+05:30', timestamptz '2027-01-11 21:00+05:30', 'SCHEDULED'),
    ('PlayStation 5 Slim, Disc Edition',   'electronics',  'meera', 'Two controllers, 1 TB, bought in October 2026.',                           'ps5',          42000.00, 1000.00, timestamptz '2027-01-08 10:00+05:30', timestamptz '2027-01-13 21:00+05:30', 'SCHEDULED'),
    ('Pattachitra Scroll of Jagannath',    'art',          'asha',  'Odisha palm-leaf style on cloth, 5 ft scroll.',                            'pattachitra',  14000.00,  500.00, timestamptz '2027-01-10 10:00+05:30', timestamptz '2027-01-16 21:00+05:30', 'SCHEDULED'),
    ('Mughal Era Silver Coin',             'collectibles', 'meera', 'Shah Jahan rupee, 11.4 g, with an authenticity report.',                   'coin',         38000.00, 1000.00, timestamptz '2027-01-13 10:00+05:30', timestamptz '2027-01-20 21:00+05:30', 'SCHEDULED'),
    ('Sheesham Wood Bookshelf',            'home-living',  'rohan', 'Five shelves, 6 ft tall, honey finish, Jodhpur-made.',                     'bookshelf',    16500.00,  500.00, timestamptz '2027-01-16 10:00+05:30', timestamptz '2027-01-21 21:00+05:30', 'SCHEDULED'),
    ('Kookaburra Kahuna Cricket Bat',      'sports',       'asha',  'Grade 1 English willow, knocked in, short handle.',                        'kookaburra',   21000.00,  500.00, timestamptz '2027-01-19 10:00+05:30', timestamptz '2027-01-24 21:00+05:30', 'SCHEDULED')
) AS s(title, category_slug, seller, description, image_seed, starting_price, minimum_increment, start_time, end_time, status)
JOIN categories c ON c.slug = s.category_slug
JOIN users u ON lower(u.email) = s.seller || '@biddly.dev'
WHERE NOT EXISTS (SELECT 1 FROM auctions a WHERE a.title = s.title);
