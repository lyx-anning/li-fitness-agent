-- =============================================================
-- 动作库种子数据（M0）：公共库 GLOBAL / ACTIVE 高频动作 ~50 个
-- 幂等：命中部分唯一索引 uk_exercise_global_name 时跳过，可重复执行
-- 枚举码须与 com.seldon.fitnessagent.model.enums 保持一致
-- 执行：psql -h localhost -U postgres -d <库> -f deploy/db/seed-exercise.sql
-- =============================================================

INSERT INTO exercise (name, name_en, aliases, category, primary_muscle, secondary_muscles, equipment, difficulty, contraindications) VALUES
-- 胸
('杠铃卧推', 'Barbell Bench Press', '平板卧推,卧推', 'STRENGTH', 'CHEST', 'TRICEPS,SHOULDER', 'BARBELL', 'INTERMEDIATE', 'SHOULDER'),
('上斜哑铃卧推', 'Incline Dumbbell Press', '上斜卧推', 'STRENGTH', 'CHEST', 'SHOULDER,TRICEPS', 'DUMBBELL', 'INTERMEDIATE', NULL),
('哑铃卧推', 'Dumbbell Bench Press', NULL, 'STRENGTH', 'CHEST', 'TRICEPS,SHOULDER', 'DUMBBELL', 'BEGINNER', NULL),
('俯卧撑', 'Push-up', '伏地挺身', 'STRENGTH', 'CHEST', 'TRICEPS,CORE', 'BODYWEIGHT', 'BEGINNER', 'WRIST'),
('钻石俯卧撑', 'Diamond Push-up', NULL, 'STRENGTH', 'CHEST', 'TRICEPS', 'BODYWEIGHT', 'INTERMEDIATE', 'WRIST'),
('蝴蝶机夹胸', 'Pec Deck Fly', '夹胸', 'STRENGTH', 'CHEST', NULL, 'MACHINE', 'BEGINNER', NULL),
-- 背
('引体向上', 'Pull-up', '正手引体', 'STRENGTH', 'BACK', 'ARMS,CORE', 'BODYWEIGHT', 'INTERMEDIATE', 'SHOULDER'),
('高位下拉', 'Lat Pulldown', '下拉', 'STRENGTH', 'BACK', 'ARMS', 'MACHINE', 'BEGINNER', NULL),
('杠铃划船', 'Barbell Row', '俯身划船', 'STRENGTH', 'BACK', 'ARMS,CORE', 'BARBELL', 'INTERMEDIATE', 'LOWER_BACK'),
('坐姿绳索划船', 'Seated Cable Row', '坐姿划船', 'STRENGTH', 'BACK', 'ARMS', 'CABLE', 'BEGINNER', 'LOWER_BACK'),
('单臂哑铃划船', 'One-arm Dumbbell Row', NULL, 'STRENGTH', 'BACK', 'ARMS,CORE', 'DUMBBELL', 'BEGINNER', NULL),
('硬拉', 'Deadlift', '传统硬拉', 'STRENGTH', 'BACK', 'LEGS,CORE', 'BARBELL', 'ADVANCED', 'LOWER_BACK'),
-- 腿臀
('杠铃深蹲', 'Barbell Squat', '深蹲,自由深蹲', 'STRENGTH', 'LEGS', 'CORE,BACK', 'BARBELL', 'INTERMEDIATE', 'KNEE,LOWER_BACK'),
('高脚杯深蹲', 'Goblet Squat', NULL, 'STRENGTH', 'LEGS', 'CORE', 'KETTLEBELL', 'BEGINNER', 'KNEE'),
('哑铃弓步蹲', 'Dumbbell Lunge', '箭步蹲,弓步', 'STRENGTH', 'LEGS', 'CORE', 'DUMBBELL', 'BEGINNER', 'KNEE'),
('保加利亚分腿蹲', 'Bulgarian Split Squat', '后脚抬高蹲', 'STRENGTH', 'LEGS', 'CORE', 'BODYWEIGHT', 'INTERMEDIATE', 'KNEE'),
('腿举', 'Leg Press', '倒蹬', 'STRENGTH', 'LEGS', NULL, 'MACHINE', 'BEGINNER', 'KNEE'),
('罗马尼亚硬拉', 'Romanian Deadlift', 'RDL,直腿硬拉', 'STRENGTH', 'LEGS', 'BACK', 'BARBELL', 'INTERMEDIATE', 'LOWER_BACK'),
('腿屈伸', 'Leg Extension', NULL, 'STRENGTH', 'LEGS', NULL, 'MACHINE', 'BEGINNER', 'KNEE'),
('坐姿腿弯举', 'Seated Leg Curl', '腿弯举', 'STRENGTH', 'LEGS', NULL, 'MACHINE', 'BEGINNER', NULL),
('臀桥', 'Glute Bridge', '臀推,杠铃臀桥', 'STRENGTH', 'LEGS', 'CORE', 'BODYWEIGHT', 'BEGINNER', NULL),
-- 肩
('站姿杠铃推举', 'Standing Overhead Press', '实力举,OHP', 'STRENGTH', 'SHOULDER', 'ARMS,CORE', 'BARBELL', 'INTERMEDIATE', 'LOWER_BACK'),
('哑铃肩推', 'Dumbbell Shoulder Press', '坐姿推肩', 'STRENGTH', 'SHOULDER', 'ARMS', 'DUMBBELL', 'BEGINNER', 'SHOULDER'),
('哑铃侧平举', 'Dumbbell Lateral Raise', '侧平举', 'STRENGTH', 'SHOULDER', NULL, 'DUMBBELL', 'BEGINNER', NULL),
('绳索面拉', 'Face Pull', '面拉', 'STRENGTH', 'SHOULDER', 'BACK', 'CABLE', 'BEGINNER', NULL),
('哑铃俯身飞鸟', 'Dumbbell Rear Delt Fly', '反向飞鸟', 'STRENGTH', 'SHOULDER', 'BACK', 'DUMBBELL', 'BEGINNER', NULL),
-- 手臂
('杠铃弯举', 'Barbell Curl', NULL, 'STRENGTH', 'ARMS', NULL, 'BARBELL', 'BEGINNER', 'LOWER_BACK'),
('交替哑铃弯举', 'Alternating Dumbbell Curl', '哑铃弯举', 'STRENGTH', 'ARMS', NULL, 'DUMBBELL', 'BEGINNER', NULL),
('锤式弯举', 'Hammer Curl', NULL, 'STRENGTH', 'ARMS', 'BACK', 'DUMBBELL', 'BEGINNER', NULL),
('绳索下压', 'Triceps Pushdown', '三头下压', 'STRENGTH', 'ARMS', NULL, 'CABLE', 'BEGINNER', 'ELBOW'),
('仰卧臂屈伸', 'Skull Crusher', '碎颅者', 'STRENGTH', 'ARMS', NULL, 'BARBELL', 'INTERMEDIATE', 'ELBOW'),
('双杠臂屈伸', 'Dips', '臂屈伸', 'STRENGTH', 'ARMS', 'CHEST,SHOULDER', 'BODYWEIGHT', 'INTERMEDIATE', 'SHOULDER'),
-- 核心
('平板支撑', 'Plank', NULL, 'STRENGTH', 'CORE', NULL, 'BODYWEIGHT', 'BEGINNER', NULL),
('侧平板支撑', 'Side Plank', NULL, 'STRENGTH', 'CORE', NULL, 'BODYWEIGHT', 'BEGINNER', NULL),
('卷腹', 'Crunch', NULL, 'STRENGTH', 'CORE', NULL, 'BODYWEIGHT', 'BEGINNER', 'NECK'),
('死虫', 'Dead Bug', '死虫式', 'STRENGTH', 'CORE', NULL, 'BODYWEIGHT', 'BEGINNER', NULL),
('俄罗斯转体', 'Russian Twist', NULL, 'STRENGTH', 'CORE', NULL, 'DUMBBELL', 'INTERMEDIATE', 'LOWER_BACK'),
('悬垂举腿', 'Hanging Leg Raise', NULL, 'STRENGTH', 'CORE', 'ARMS', 'BODYWEIGHT', 'ADVANCED', 'SHOULDER'),
('登山跑', 'Mountain Climber', NULL, 'CARDIO', 'CORE', 'SHOULDER', 'BODYWEIGHT', 'BEGINNER', 'WRIST'),
-- 有氧
('开合跳', 'Jumping Jack', NULL, 'CARDIO', 'CARDIO', NULL, 'BODYWEIGHT', 'BEGINNER', 'KNEE'),
('波比跳', 'Burpee', '波比', 'CARDIO', 'CARDIO', 'CHEST,LEGS', 'BODYWEIGHT', 'ADVANCED', 'KNEE,HYPERTENSION'),
('高抬腿', 'High Knees', NULL, 'CARDIO', 'CARDIO', 'CORE', 'BODYWEIGHT', 'BEGINNER', 'KNEE'),
('跳绳', 'Jump Rope', NULL, 'CARDIO', 'CARDIO', NULL, 'OTHER', 'BEGINNER', 'KNEE'),
('壶铃摆荡', 'Kettlebell Swing', '壶铃摇摆', 'CARDIO', 'CARDIO', 'LEGS,CORE', 'KETTLEBELL', 'INTERMEDIATE', 'LOWER_BACK'),
('动感单车', 'Spinning Bike', '骑行台,固定自行车', 'CARDIO', 'CARDIO', 'LEGS', 'MACHINE', 'BEGINNER', NULL),
('划船机', 'Rowing Machine', '测功仪', 'CARDIO', 'CARDIO', 'BACK,ARMS', 'MACHINE', 'BEGINNER', 'LOWER_BACK'),
('跑步机快走', 'Treadmill Incline Walk', '坡度走', 'CARDIO', 'CARDIO', 'LEGS', 'MACHINE', 'BEGINNER', NULL),
('战绳', 'Battle Rope', NULL, 'CARDIO', 'CARDIO', 'ARMS,SHOULDER', 'OTHER', 'INTERMEDIATE', 'SHOULDER'),
-- 柔韧
('猫牛式', 'Cat-Cow Stretch', NULL, 'FLEXIBLE', 'FLEXIBILITY', 'CORE', 'BODYWEIGHT', 'BEGINNER', NULL),
('婴儿式', 'Child''s Pose', '儿童式', 'FLEXIBLE', 'FLEXIBILITY', 'BACK', 'BODYWEIGHT', 'BEGINNER', 'KNEE'),
('站姿股四头肌拉伸', 'Standing Quad Stretch', NULL, 'FLEXIBLE', 'FLEXIBILITY', 'LEGS', 'BODYWEIGHT', 'BEGINNER', NULL),
('坐姿腘绳肌拉伸', 'Seated Hamstring Stretch', NULL, 'FLEXIBLE', 'FLEXIBILITY', 'LEGS', 'BODYWEIGHT', 'BEGINNER', NULL),
('肩部交叉拉伸', 'Cross-body Shoulder Stretch', NULL, 'FLEXIBLE', 'FLEXIBILITY', 'ARMS', 'BODYWEIGHT', 'BEGINNER', NULL),
('髋屈肌弓步拉伸', 'Kneeling Hip Flexor Stretch', '跪姿髋拉伸', 'FLEXIBLE', 'FLEXIBILITY', 'LEGS', 'BODYWEIGHT', 'BEGINNER', 'KNEE')
ON CONFLICT (name) WHERE is_deleted = FALSE AND scope = 'GLOBAL' DO NOTHING;
