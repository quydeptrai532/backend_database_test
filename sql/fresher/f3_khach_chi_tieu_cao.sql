-- F3. Khách chi tiêu cao (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
select c.full_name,
       c.email,
       count(b.id)         as so_lan_dat,
       sum(b.total_amount) as tong_chi_tieu
from customers c
         join bookings b on b.customer_id = c.id
where b.status = 'CONFIRMED'
group by c.id, c.full_name, c.email
having sum(b.total_amount) >= 500000
order by tong_chi_tieu desc, c.email asc;