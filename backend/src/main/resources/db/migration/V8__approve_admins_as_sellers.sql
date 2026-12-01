-- R32: an admin is also an approved seller. User.makeAdmin() does this for new admins; this covers admins that
-- already exist, including any promoted by hand in SQL.
UPDATE users SET seller_status = 'APPROVED' WHERE role = 'ADMIN' AND seller_status <> 'APPROVED';
