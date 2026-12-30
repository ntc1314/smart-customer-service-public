package com.smart.workorder.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.smart.workorder.entity.WorkOrderMessage;

import java.util.List;

public interface WorkOrderMessageService extends IService<WorkOrderMessage> {

    /**
     * 发送一条工单对话消息。
     *
     * @param orderId    工单ID
     * @param senderType 发送方类型：CUSTOMER / STAFF / AI / SYSTEM
     * @param senderId   发送方用户ID
     * @param senderName 发送方名称
     * @param content    消息内容
     * @param internal   是否内部备注（仅客服可见，对客不可见）
     * @return 已保存的消息
     */
    WorkOrderMessage postMessage(Long orderId, String senderType, String senderId,
                                 String senderName, String content, boolean internal);

    /**
     * 发送一条工单对话消息（支持图片）。
     *
     * @param orderId    工单ID
     * @param senderType 发送方类型：CUSTOMER / STAFF / AI / SYSTEM
     * @param senderId   发送方用户ID
     * @param senderName 发送方名称
     * @param content    消息内容（图片消息存放图片 URL）
     * @param internal   是否内部备注（仅客服可见，对客不可见）
     * @param contentType 消息类型：TEXT / IMAGE，为空按 TEXT 处理
     * @param mediaUrl    图片地址（contentType=IMAGE 时必填）
     * @return 已保存的消息
     */
    WorkOrderMessage postMessage(Long orderId, String senderType, String senderId,
                                 String senderName, String content, boolean internal,
                                 String contentType, String mediaUrl);

    /**
     * 查询工单对话消息。
     *
     * @param orderId        工单ID
     * @param includeInternal 是否包含内部备注（客户传 false，仅看对客可见消息）
     * @return 按时间升序的消息列表
     */
    List<WorkOrderMessage> listMessages(Long orderId, boolean includeInternal);
}
