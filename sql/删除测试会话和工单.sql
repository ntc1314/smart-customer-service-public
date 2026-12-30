SET FOREIGN_KEY_CHECKS = 0;

USE db_chat;
TRUNCATE TABLE chat_message;
TRUNCATE TABLE chat_session_feedback;
TRUNCATE TABLE chat_session;

USE db_workorder;
TRUNCATE TABLE work_order_log;
TRUNCATE TABLE work_order;

USE db_customer;
TRUNCATE TABLE customer_feedback;

USE db_ai;
TRUNCATE TABLE intent_record;

SET FOREIGN_KEY_CHECKS = 1;
