-- V18(拆分-b): I2 客服性能指标差异化（initdb.d 安全版，显式 USE db_staff）
-- 与 V18__seed_i1_i2_test_data.sql 的 staff 段等价，独立成文件以便 docker initdb 挂载。
-- 幂等：UPDATE 设固定值，重跑只重设同值。
SET NAMES utf8mb4;
USE db_staff;

SELECT '=== I2 客服性能指标差异化（用于加权分配对比） ===' AS '';

-- 给不同客服设置不同的响应时长与满意度，体现加权差异
-- weight = (1 / avgResponseTime) * satisfactionScore
SET @rn := 0;
UPDATE staff s
JOIN (SELECT id, (@rn := @rn + 1) AS rn FROM staff ORDER BY id) t ON t.id = s.id
SET s.avg_response_time = CASE t.rn
        WHEN 1 THEN 15.0
        WHEN 2 THEN 22.0
        WHEN 3 THEN 28.0
        WHEN 4 THEN 35.0
        WHEN 5 THEN 42.0
        ELSE 30.0 END,
    s.satisfaction_score = CASE t.rn
        WHEN 1 THEN 4.8
        WHEN 2 THEN 4.5
        WHEN 3 THEN 4.2
        WHEN 4 THEN 3.9
        WHEN 5 THEN 3.6
        ELSE 3.0 END;

SELECT id, username, real_name,
       avg_response_time AS 响应时长秒,
       satisfaction_score AS 满意度,
       ROUND((1.0 / avg_response_time) * satisfaction_score, 4) AS 加权分数
FROM staff ORDER BY 加权分数 DESC;
