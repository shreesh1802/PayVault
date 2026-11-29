-- Demo data: the same two accounts the console app creates on its first run.
-- PIN hashes are SHA-256 of "1234" (S001) and "4321" (C001), exactly what PinHasher produces.
USE payvault;

INSERT INTO accounts (account_no, holder_name, account_type, balance, pin_hash)
VALUES ('S001', 'Aman',   'SAVINGS', 5000.00, '03ac674216f3e15c761ee1a5e255f067953623c8b388b4459e13f978d7c846f4'),
       ('C001', 'Ritesh', 'CURRENT', 2000.00, 'fe2592b42a727e977f055947385b709cc82b16b9a87f88c6abf3900d65d0cdc3');

INSERT INTO transactions (account_no, type, amount, note)
VALUES ('S001', 'DEPOSIT', 5000.00, 'Opening Balance'),
       ('C001', 'DEPOSIT', 2000.00, 'Opening Balance');