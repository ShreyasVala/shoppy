INSERT INTO products (id, name, description, price, created_at) VALUES
 ('11111111-1111-1111-1111-111111111111','Mechanical Keyboard','87-key hot-swappable',120.00,now()),
 ('22222222-2222-2222-2222-222222222222','Wireless Mouse','Ergonomic, 6 buttons',35.50,now()),
 ('33333333-3333-3333-3333-333333333333','Laptop Sticker','Demo product - price 0.99 triggers payment failure',0.99,now())
ON CONFLICT (id) DO NOTHING;
