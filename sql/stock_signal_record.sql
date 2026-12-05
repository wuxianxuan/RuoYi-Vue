-- 信号日记录表：股票某次回调后首次满足 9天趋势上涨/连涨9天突破 的信号日
-- 每只股票可有多条（每次回调后再满足记一条），间隔由观察池滚动窗口(10交易日)自然保证
create table if not exists stock_signal_record (
    id bigint auto_increment primary key,
    stock_code varchar(20) not null,
    entry_date date not null,
    create_time datetime default current_timestamp,
    index idx_stock_date (stock_code, entry_date)
) engine=InnoDB default charset=utf8mb4 comment='信号日记录：股票回调后首次满足条件的信号日，每次回调记一条';
