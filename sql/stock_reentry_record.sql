-- 重复突破记录表：观察池股票回调后再次满足 9天趋势上涨/连涨9天突破，每次间隔 >=10 交易日
create table if not exists stock_reentry_record (
    id bigint auto_increment primary key,
    stock_code varchar(20) not null,
    entry_date date not null,
    create_time datetime default current_timestamp,
    index idx_stock_date (stock_code, entry_date)
) engine=InnoDB default charset=utf8mb4 comment='重复突破记录：观察池股票回调后再次满足条件，每次间隔>=10交易日';
