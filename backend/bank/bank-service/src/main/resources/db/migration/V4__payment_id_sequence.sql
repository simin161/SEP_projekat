-- Brojac za nove payment_id vrednosti (forme koje banka pravi na zahtev PSP-a).
-- Pocinje od 100000 da se ne sudari sa demo formama 1001-1003 iz V3.
CREATE SEQUENCE payment_id_seq START WITH 100000;