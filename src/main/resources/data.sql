-- 95 "Doe" rows share only five first names, so the id tie-breaker really matters.
INSERT INTO customer (firstname, lastname)
SELECT CASE MOD(X, 5)
           WHEN 0 THEN 'Alice'
           WHEN 1 THEN 'Bob'
           WHEN 2 THEN 'Carol'
           WHEN 3 THEN 'David'
           ELSE 'Emma'
       END,
       'Doe'
FROM SYSTEM_RANGE(1, 95);

INSERT INTO customer (firstname, lastname)
SELECT 'John', 'Smith'
FROM SYSTEM_RANGE(1, 10);
