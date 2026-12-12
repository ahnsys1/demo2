create table if not exists admin_user (
    username varchar(80) primary key,
    password_hash varchar(64) not null,
    must_change_password boolean not null default true
);

insert into admin_user (username, password_hash, must_change_password)
values ('admin', '4c1379bd6587cea8dbb484ff:c8e452373e0c71c7366e3b59bd0d29d2', true)
on conflict (username) do nothing;