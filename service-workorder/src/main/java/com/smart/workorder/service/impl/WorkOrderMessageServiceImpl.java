package com.smart.workorder.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smart.common.constant.CommonConst;
import com.smart.common.exception.BusinessException;
import com.smart.workorder.entity.WorkOrder;
import com.smart.workorder.entity.WorkOrderMessage;
import com.smart.workorder.mapper.WorkOrderMessageMapper;
import com.smart.workorder.notify.NotificationService;
import com.smart.workorder.service.WorkOrderMessageService;
import com.smart.workorder.service.WorkOrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class WorkOrderMessageServiceImpl extends ServiceImpl<WorkOrderMessageMapper, WorkOrderMessage>
        implements WorkOrderMessageService {

    private final WorkOrderService workOrderService;
    private final NotificationService notificationService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public WorkOrderMessage postMessage(Long orderId, String senderType, String senderId,
                                        String senderName, String content, boolean internal) {
        return postMessage(orderId, senderType, senderId, senderName, content, internal, null, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public WorkOrderMessage postMessage(Long orderId, String senderType, String senderId,
                                        String senderName, String content, boolean internal,
                                        String contentType, String mediaUrl) {
        WorkOrder order = workOrderService.getById(orderId);
        if (order == null) {
            throw new BusinessException("工单不存在");
        }
        if (order.getStatus() != null
                && CommonConst.WORKORDER_STATUS_CLOSED.equalsIgnoreCase(order.getStatus())) {
            throw new BusinessException("工单已关闭，无法继续留言，如需沟通请先重新打开");
        }

        boolean isImage = CommonConst.CONTENT_TYPE_IMAGE.equalsIgnoreCase(contentType);
        String finalUrl = isImage ? mediaUrl : null;
        if (isImage && !StringUtils.hasText(finalUrl)) {
            throw new BusinessException("图片消息缺少图片地址");
        }
        // 图片消息的 content 与 mediaUrl 冗余存放同一 URL，与聊天消息保持一致
        String finalContent = isImage ? finalUrl : content;
        if (!StringUtils.hasText(finalContent)) {
            throw new BusinessException("消息内容不能为空");
        }

        WorkOrderMessage message = new WorkOrderMessage();
        message.setOrderId(orderId);
        message.setSenderType(senderType);
        message.setSenderId(senderId);
        message.setSenderName(senderName);
        message.setContent(finalContent);
        message.setContentType(isImage ? CommonConst.CONTENT_TYPE_IMAGE : CommonConst.CONTENT_TYPE_TEXT);
        message.setMediaUrl(finalUrl);
        message.setIsInternal(internal ? 1 : 0);
        this.save(message);

        // 通知联动：客户留言 -> 通知处理人；客服对客回复 -> 通知客户；内部备注不通知客户
        // 图片消息统一以「[图片]」呈现，避免把一长串 URL 推进通知里
        String notifyText = isImage ? "[图片]" : truncate(finalContent);
        if ("CUSTOMER".equals(senderType)) {
            Long handlerId = toUserId(order.getHandler());
            if (handlerId != null) {
                notificationService.create(handlerId, "WORKORDER_CUSTOMER_MSG", "客户留言",
                        "工单 " + order.getOrderNo() + " 收到客户留言：" + notifyText, orderId);
            }
        } else if (!internal) {
            if (order.getCustomerId() != null) {
                notificationService.create(order.getCustomerId(), "WORKORDER_REPLY", "工单新回复",
                        "工单 " + order.getOrderNo() + " 收到客服回复：" + notifyText, orderId);
            }
        }

        log.info("工单消息已发送: orderId={}, senderType={}, internal={}, contentType={}",
                orderId, senderType, internal, message.getContentType());
        return message;
    }

    @Override
    public List<WorkOrderMessage> listMessages(Long orderId, boolean includeInternal) {
        LambdaQueryWrapper<WorkOrderMessage> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(WorkOrderMessage::getOrderId, orderId);
        if (!includeInternal) {
            wrapper.eq(WorkOrderMessage::getIsInternal, 0);
        }
        wrapper.orderByAsc(WorkOrderMessage::getCreateTime);
        return this.list(wrapper);
    }

    private Long toUserId(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String truncate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() > 50 ? text.substring(0, 50) + "…" : text;
    }
}
