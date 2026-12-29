CREATE TABLE customers (id INT PRIMARY KEY, full_name VARCHAR(100), email VARCHAR(100), migration_version VARCHAR(20));
CREATE TABLE countries (code VARCHAR(2) PRIMARY KEY, name VARCHAR(100), population BIGINT, migration_version VARCHAR(20));
CREATE TABLE courses (id INT PRIMARY KEY, title VARCHAR(100), price DECIMAL(10, 2), version VARCHAR(20));
