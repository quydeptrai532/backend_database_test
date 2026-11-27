-- F1. Lệnh CREATE TABLE reviews (xem đề). Chỉ tạo bảng reviews, không sửa bảng có sẵn.
create table reviews (
                         id          bigint auto_increment primary key,
                         customer_id bigint       not null,
                         movie_id    bigint       not null,
                         rating      int          not null,
                         content     varchar(500),
                         created_at  timestamp    not null default current_timestamp,
                         constraint fk_reviews_customer foreign key (customer_id) references customers (id),
                         constraint fk_reviews_movie    foreign key (movie_id)    references movies (id),
                         constraint ck_reviews_rating   check (rating between 1 and 5),
                         constraint uq_reviews_cust_mov unique (customer_id, movie_id)
);