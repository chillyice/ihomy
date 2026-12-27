"""Deterministic household scenarios for the isolated automation database."""


def add_scenarios(insert, sizes):
    insert('sys_backup_policy', 'id,name,modules,schedule_type,schedule_time,enabled,created_by',
           "73001,'QA 每日备份','MEMBER,LIFE,SCHEDULE','DAILY','03:30',0,73005")
    insert('report_alert', 'id,fingerprint,level,logger,title,sample_message,occurrence_count,window_seconds,threshold,first_seen,last_seen,status,notified',
           "73001,SHA2('QA offline test',256),'WARN','qa.fixture','QA 模拟告警','测试数据，供确认操作使用',3,300,3,NOW()-INTERVAL 1 MINUTE,NOW(),'OPEN',2")
    insert('sys_user_group', 'id,name,family_id,created_by', "73001,'周末小组',73001,73001")
    insert('sys_user_group_member', 'id,group_id,user_id', '73001,73001,73002')
    insert('family_apply', 'id,user_id,family_id,message', "73001,73009,73001,'QA 待审批申请'")
    insert('family_invitation_code', 'id,code,family_id,preset_role_id,max_uses,expires_at,created_by',
           "73001,'QA73001MEMBER',73001,(SELECT id FROM sys_role WHERE role_code='MEMBER'),5,CURDATE()+INTERVAL 90 DAY,73001")
    insert('family_user_label', 'id,user_id,family_id,label,color', "73001,73002,73001,'大厨','#237651'")
    insert('family_tree', 'id,family_id,name,user_id,generation', "73001,73001,'QA owner',73001,1")
    insert('family_tree', 'id,family_id,name,user_id,generation,father_id', "73002,73001,'QA child',73003,2,73001")
    insert('family_announcement', 'id,family_id,title,created_by', "73001,73001,'周末一起做早餐',73001")
    insert('family_notification', 'id,receiver_id,type,content,source_id,content_type,content_id',
           "73001,73001,'comment','成员评论了早餐计划',73002,'blog',73003")
    insert('family_chat_message', 'id,family_id,sender_id,content', "73001,73001,73002,'早餐材料已备好'")
    insert('family_chat_read', 'id,user_id,family_id,last_read_msg_id', '73001,73002,73001,73001')
    insert('sys_chat_dm_message', 'id,sender_id,recipient_id,content', "73001,73006,73001,'圈内家庭确认参加'")
    insert('family_share_default', 'id,family_id,target_family_id,created_by', '73001,73001,73002,73001')
    add_content(insert, sizes)
    add_life(insert)
    add_finance(insert)
    add_health(insert)
    add_games(insert)


def add_content(insert, sizes):
    insert('content_blog_category', 'id,name,family_id', "73001,'早餐',73001")
    for row, level in enumerate(('PUBLIC', 'CIRCLE', 'FAMILY', 'PRIVATE'), 73001):
        image = f"/files/automation/{level.lower()}.png"
        insert('content_blog', 'id,title,content,cover_image,category,author_id,family_id,status,visibility,like_count',
               f"{row},'早餐计划 {level}','## 周末早餐', '{image}','早餐',73001,73001,'PUBLISHED','{level}',{int(row == 73003)}")
        insert('content_photo_album', 'id,name,visibility,cover_photo_url,family_id,created_by',
               f"{row},'QA {level}','{level}','{image}',73001,73001")
        insert('content_photo', 'id,album_id,url,title,taken_at,author_id,family_id,visibility',
               f"{row},{row},'{image}','QA {level}',NOW(),73001,73001,'{level}'")
    for identifier, kind in enumerate(('blog', 'album'), 73002):
        insert('content_audience', 'id,content_type,content_id,owner_family_id,target_id,source_circle_id,granted_by',
               f"{identifier},'{kind}',73002,73001,73002,73001,73001")
    insert('content_blog', 'id,title,content,author_id,family_id,status,visibility',
           "73005,'待发布草稿','草稿正文',73002,73001,'DRAFT','PRIVATE'")
    insert('content_comment', 'id,content_type,content_id,content,author_id,family_id',
           "73001,'blog',73003,'我来准备牛奶',73002,73001")
    insert('content_like', 'id,content_type,content_id,user_id,family_id', "73001,'blog',73003,73002,73001")
    insert('content_video_wish', 'id,title,requester_id,family_id', "73001,'周末纪录片',73002,73001")
    insert('content_music_playlist', 'id,family_id,name,track_count,created_by', "73001,73001,'晨曲',1,73001")
    insert('content_music_playlist_track', 'id,playlist_id,music_id', '73001,73001,73001')
    insert('content_book_category', 'id,name,family_id', "73001,'烹饪',73001")
    for row, kind in [(73003, 'PDF'), (73004, 'TXT'), (73005, 'MOBI')]:
        insert('content_book', 'id,title,file_url,file_format,uploader_id,family_id,visibility',
               f"{row},'QA {kind}','/files/automation/reading.{kind.lower()}','{kind}',73001,73001,'FAMILY'")
    insert('content_book_category_rel', 'id,book_id,category_id', '73001,73001,73001')
    insert('content_book_borrow', 'id,book_id,user_id,family_id,status,progress', "73001,73001,73002,73001,'READING',25")
    insert('content_book_bookmark', 'id,book_id,user_id,family_id,cfi,label',
           "73001,73001,73002,73001,'epubcfi(/6/2!/4/2/1:0)','第一章'")
    insert('family_file', 'id,family_id,uploader_id,file_name,file_url,mime_type,file_size',
           f"73001,73001,73001,'notes.txt','/files/automation/notes.txt','text/plain',{sizes['notes.txt']}")
    insert('sys_storage_device', 'id,family_id,name,device_type,root_path,created_by',
           "73001,73001,'测试挂载盘','MOUNT','/opt/ihomy/uploads/qa-mount',73001")
    tree = """'{"layout":"logicalStructure","root":{"data":{"text":"早餐"},"children":[{"data":{"text":"燕麦"},"children":[]}]}}'"""
    insert('content_mindmap', 'id,family_id,user_id,title,data', f"73001,73001,73001,'早餐脑图',{tree}")
    insert('content_mindmap_snapshot', 'id,mindmap_id,family_id,user_id,title,data,source',
           f"73001,73001,73001,73001,'第一版',{tree},'MANUAL'")
    insert('content_photo_album', 'id,name,family_id,created_by,deleted,deleted_at', "73005,'待恢复相册',73001,73001,1,NOW()")
    insert('content_photo', 'id,album_id,url,title,author_id,family_id,deleted,deleted_at',
           "73005,73003,'/files/automation/trash.png','待恢复照片',73001,73001,1,NOW()")
    insert('content_video', 'id,title,video_url,uploader_id,family_id,deleted,deleted_at',
           "73002,'待恢复短片','/files/automation/trash.mp4',73001,73001,1,NOW()")
    insert('content_book', 'id,title,file_url,file_format,uploader_id,family_id,deleted,deleted_at',
           "73002,'待恢复书籍','/files/automation/trash.epub','EPUB',73001,73001,1,NOW()")


def add_life(insert):
    insert('family_anniversary', 'id,name,month,day,family_id,created_by',
           "73001,'家庭日',MONTH(CURDATE()+INTERVAL 2 DAY),DAY(CURDATE()+INTERVAL 2 DAY),73001,73001")
    insert('family_anniversary_member', 'id,anniversary_id,user_id,family_id', '73001,73001,73003,73001')
    insert('family_plan', 'id,family_id,title,target_date,created_by', "73001,73001,'准备早餐',CURDATE()+INTERVAL 1 DAY,73001")
    insert('family_plan_task', 'id,plan_id,title,assignee_id,due_date', "73001,73001,'购买牛奶',73002,CURDATE()")
    insert('family_reminder', 'id,family_id,title,remind_date,remind_time,plan_id,created_by',
           "73001,73001,'准备早餐',CURDATE()+INTERVAL 1 DAY,'08:00:00',73001,73001")
    insert('family_reminder', 'id,family_id,title,remind_date,remind_time,repeat_type,created_by',
           "73002,73001,'阅读',CURDATE()-INTERVAL 1 DAY,'19:00:00','DAILY',73001")
    insert('family_reminder_check', 'id,reminder_id,family_id,check_date,done_by', '73001,73002,73001,CURDATE()-INTERVAL 1 DAY,73001')
    insert('content_wish', 'id,family_id,title,requester_id', "73001,73001,'家庭野餐',73003")
    insert('family_task', 'id,family_id,title,reward_type,reward_points,created_by', "73001,73001,'收拾餐桌','POINTS',5,73001")
    insert('family_task', 'id,family_id,title,status,assignee_id,created_by', "73002,73001,'整理书架','REVIEW',73003,73001")
    insert('family_checkin', 'id,user_id,family_id,checkin_date,points,streak', '73001,73003,73001,CURDATE()-INTERVAL 1 DAY,5,1')
    for row, kind, amount, balance in [(73001, 'CHECKIN', 5, 5), (73002, 'REWARD', 50, 55), (73003, 'REDEEM', -10, 45)]:
        insert('family_points_record', 'id,user_id,family_id,change_type,`change`,balance,remark',
               f"{row},73003,73001,'{kind}',{amount},{balance},'QA 积分'")
    insert('family_points_product', 'id,family_id,name,points,stock,created_by', "73001,73001,'选一部电影',10,9,73001")
    insert('family_points_order', 'id,user_id,family_id,product_id,product_name,points_spent',
           "73001,73003,73001,73001,'选一部电影',10")
    insert('family_house', 'id,family_id,name,created_by', "73001,73001,'测试住宅',73001")
    insert('family_house_share', 'id,house_id,grantee_family_id,created_by', '73001,73001,73002,73001')
    insert('family_room', 'id,family_id,house_id,name,created_by', "73001,73001,73001,'厨房',73001")
    insert('family_furniture', 'id,family_id,room_id,name,type,created_by', "73001,73001,73001,'厨房冰箱','冰箱',73001")
    insert('family_item', 'id,family_id,room_id,furniture_id,name,type,quantity,unit,created_by',
           "73001,73001,73001,73001,'牛奶','INGREDIENT',2,'盒',73001")
    insert('family_item', 'id,family_id,room_id,furniture_id,name,type,quantity,unit,stored_at,shelf_life,shelf_life_unit,created_by',
           "73002,73001,73001,73001,'燕麦','INGREDIENT',1,'袋',NOW(),7,'DAY',73001")
    insert('family_item', 'id,family_id,room_id,name,type,position,created_by',
           "73003,73001,73001,'量杯','KITCHENWARE','台面',73002")
    insert('family_recipe', 'id,family_id,name,category,ingredients,steps,author_id',
           '''73001,73001,'热牛奶','PORRIDGE','[{"name":"牛奶","quantity":1,"unit":"盒","ingredient_id":73001}]',
           '[{"order":1,"content":"倒入杯中并温热"}]',73001''')


def add_finance(insert):
    for uid, level in [(73002, 'WRITE'), (73003, 'READ'), (73004, 'NONE'), (73008, 'READ')]:
        insert('family_book_permission', 'id,family_id,user_id,perm_level,created_by', f"{uid},73001,{uid},'{level}',73001")
    insert('family_book_account', 'id,family_id,name,institution,card_tail,initial_balance,note,created_by',
           "73001,73001,'工资卡','测试银行','0028',20000,'日常收支',73001")
    insert('family_book_account', 'id,family_id,name,account_type,initial_balance,created_by', "73002,73001,'零钱','CASH',200,73001")
    for row, kind, amount, category, account, origin, target in [
        (73001, 'INCOME', 8000, '工资', 73001, 'NULL', 'NULL'),
        (73002, 'EXPENSE', 22, '餐饮', 73002, 'NULL', 'NULL'),
        (73003, 'TRANSFER', 500, '转账', 'NULL', 73001, 73002),
    ]:
        insert('family_book_record', 'id,family_id,type,amount,category,record_date,created_by,account_id,from_account_id,to_account_id',
               f"{row},73001,'{kind}',{amount},'{category}',CURDATE(),73001,{account},{origin},{target}")
    insert('family_book_budget', 'id,family_id,category,amount,note,created_by', "73001,73001,'餐饮',1500,'工作日午餐',73001")
    insert('family_book_recurring', 'id,family_id,amount,category,account_id,start_date,end_date,remark,created_by',
           "73001,73001,68,'通信',73001,CURDATE()+INTERVAL 7 DAY,CURDATE()+INTERVAL 1 YEAR,'套餐',73001")
    insert('family_finance_product', 'id,family_id,name,principal,annual_rate,term_months,start_date,end_date,created_by',
           "73001,73001,'一年定期',3000,1.8,12,CURDATE(),CURDATE()+INTERVAL 1 YEAR,73001")
    insert('family_loan', 'id,family_id,name,amount,months,rate,loan_date,first_pay_date,account_id,created_by',
           "73001,73001,'测试住房贷款',120000,120,3.5,CURDATE(),CURDATE()+INTERVAL 1 MONTH,73001,73001")
    insert('family_loan_event', 'id,loan_id,effective_period,type,rate,trigger_date',
           "73001,73001,7,'RATE_CHANGE',3.2,CURDATE()+INTERVAL 7 MONTH")


def add_health(insert):
    for row, uid, metric, period, amount, unit in [
        (73001, 73001, 'STEPS', 'DAY', 8200, '步'), (73002, 73002, 'STEPS', 'DAY', 3100, '步'),
        (73003, 73001, 'HEART_RATE', 'POINT', 72, 'bpm'), (73004, 73001, 'WEIGHT', 'POINT', 65, 'kg'),
    ]:
        insert('family_health_sample', 'id,family_id,user_id,metric,period,start_time,value_num,unit,source,source_app,provider',
               f"{row},73001,{uid},'{metric}','{period}',CURDATE(),{amount},'{unit}','OTHER','qa.fixture','HEALTH_CONNECT'")
    insert('family_health_workout', 'id,family_id,user_id,workout_type,start_time,end_time,duration_min,distance_km,source,source_app,provider',
           "73001,73001,73001,'WALKING',NOW()-INTERVAL 1 HOUR,NOW()-INTERVAL 30 MINUTE,30,2.1,'OTHER','qa.fixture','HEALTH_CONNECT'")
    insert('family_health_sleep', 'id,family_id,user_id,sleep_date,start_time,end_time,total_min,deep_min,light_min,stage_level,source,source_app,provider,computed_at',
           "73001,73001,73001,CURDATE(),CURDATE()-INTERVAL 8 HOUR,CURDATE(),480,120,360,'FULL','OTHER','qa.fixture','HEALTH_CONNECT',NOW()")
    for row, stage, start, end in [(73001, 'DEEP', 8, 6), (73002, 'LIGHT', 6, 0)]:
        insert('family_health_sleep_stage', 'id,family_id,user_id,sleep_id,stage,start_time,end_time,duration_min',
               f"{row},73001,73001,73001,'{stage}',CURDATE()-INTERVAL {start} HOUR,CURDATE()-INTERVAL {end} HOUR,{(start-end)*60}")


def add_games(insert):
    insert('family_game_match', 'id,family_id,game_code,mode,seed,host_id,status',
           "73002,73001,'game_snake','ASYNC_SEED',73002,73002,'WAITING'")
    for row, kind, path in [(73001, 'NES', 'games/qa-nes/demo.nes'), (73002, 'SWF', 'automation/demo.swf'),
                            (73003, 'DESKTOP', 'automation/desktop.zip')]:
        insert('game_info', 'id,family_id,user_id,name,type,file_url', f"{row},73001,73001,'QA {kind}','{kind}','/files/{path}'")
    insert('game_info', 'id,family_id,user_id,name,type,link_url', "73004,73001,73001,'QA Web','LINK','http://127.0.0.1:15173/games'")
    insert('family_game_match', 'id,family_id,game_code,mode,seed,host_id,guest_id,status,host_score,guest_score,winner_id',
           "73001,73001,'game_2048','ASYNC_SEED',73001,73001,73002,'FINISHED',256,128,73001")
    insert('family_game_room', 'id,family_id,game_code,mode,host_id,max_players,status,started_at,finished_at,winner_id',
           "73001,73001,'game_2048','PK',73001,2,'FINISHED',NOW()-INTERVAL 5 MINUTE,NOW(),73001")
    for uid, role, points in [(73001, 'HOST', 256), (73002, 'PLAYER', 128)]:
        insert('family_game_room_member', 'id,room_id,family_id,user_id,role,score,finished_at',
               f"{uid},73001,73001,{uid},'{role}',{points},NOW()")
        insert('family_game_room_round', 'id,room_id,family_id,game_code,round_no,user_id,score,is_winner',
               f"{uid},73001,73001,'game_2048',1,{uid},{points},{int(uid == 73001)}")
        result = 'WIN' if uid == 73001 else 'LOSE'
        insert('family_game_record', 'id,user_id,family_id,game_code,source,result',
               f"{uid},{uid},73001,'game_2048','ROOM','{result}'")
