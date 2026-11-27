-- F2. Doanh thu theo phim (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
select m.title,
       coalesce(sum(b.quantity), 0)     as so_ve,
       coalesce(sum(b.total_amount), 0) as doanh_thu
from movies m
         left join showtimes s on s.movie_id = m.id
         left join bookings b  on b.showtime_id = s.id and b.status = 'CONFIRMED'
group by m.id, m.title
order by doanh_thu desc, m.title asc;