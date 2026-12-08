-- 板块监控：手动选中热门板块 + 每半小时算板块涨幅
-- 1) 表
create table if not exists stock_selected_plate (
    id bigint auto_increment primary key,
    plate_name varchar(100) not null,
    create_time datetime default current_timestamp,
    unique key uk_plate (plate_name)
) engine=InnoDB default charset=utf8mb4 comment='手动选中的热门板块监控';

create table if not exists stock_plate_gain (
    id bigint auto_increment primary key,
    plate_name varchar(100) not null,
    gain decimal(10,2) null comment '平均涨幅(%)',
    stock_count int default 0 comment '成分股数量',
    calc_time datetime default current_timestamp,
    index idx_plate_time (plate_name, calc_time)
) engine=InnoDB default charset=utf8mb4 comment='板块涨幅监控历史(每半小时一条)';

-- 2) 菜单（股票管理下）
insert into sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
select '板块监控', 2000, 6, 'plate-monitor', 'stock/plateMonitor/index', '', '', 1, 0, 'C', '0', '0', '', 'chart', 'admin', sysdate(), '手动选择热门板块，开盘期间每半小时监控板块涨幅'
from dual
where not exists (select 1 from sys_menu where menu_name='板块监控' and parent_id=2000);

-- 3) 定时任务（开盘期间每半小时）
insert into sys_job (job_name, job_group, invoke_target, cron_expression, misfire_policy, concurrent, status, create_by, create_time, remark)
select '13.板块涨幅监控(每30分钟)', 'DEFAULT', 'stockPlateGainTask.calc()', '0 0/30 9-14 ? * MON-FRI', '3', '1', '0', 'admin', sysdate(), '开盘期间每半小时计算选中热门板块的平均涨幅'
from dual
where not exists (select 1 from sys_job where invoke_target='stockPlateGainTask.calc()');
