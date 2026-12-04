
INSERT INTO customers (name, city) VALUES
    ('Aarav Sharma', 'Mumbai'),
    ('Priya Nair', 'Thane'),
    ('Rohan Kulkarni', 'Pune')
ON CONFLICT DO NOTHING;

INSERT INTO products (name, category, price) VALUES
    ('Mechanical Keyboard', 'Electronics', 4500.00),
    ('Ergonomic Mouse', 'Electronics', 1800.00),
    ('Coffee Mug', 'Home', 499.00)
ON CONFLICT DO NOTHING;

INSERT INTO orders (customer_id, product_id, quantity, order_date) VALUES
    (1, 1, 1, '2026-11-10'),
    (2, 2, 2, '2026-11-15'),
    (1, 3, 3, '2026-11-20')
ON CONFLICT DO NOTHING;