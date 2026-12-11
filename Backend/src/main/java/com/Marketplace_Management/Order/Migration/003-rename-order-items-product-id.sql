--liquibase formatted sql

--changeset marketplace:order-003-rename-order_items-product_id dbms:postgresql
--comment: Rename the order item product reference to product_variant_id.
ALTER TABLE order_items RENAME COLUMN product_id TO product_variant_id;

--rollback ALTER TABLE order_items RENAME COLUMN product_variant_id TO product_id;
