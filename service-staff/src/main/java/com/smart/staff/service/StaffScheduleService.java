package com.smart.staff.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smart.common.exception.BusinessException;
import com.smart.staff.entity.StaffSchedule;
import com.smart.staff.mapper.StaffScheduleMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 客服排班服务（#10）：排班维护 + 服务时间判断（供客户侧「下班留言」提示使用）。
 */
@Slf4j
@Service
public class StaffScheduleService extends ServiceImpl<StaffScheduleMapper, StaffSchedule> {

    /** 一天内的时间点，用于判断当前是否在班次内 */
    private static final int MINUTES_PER_DAY = 24 * 60;

    /**
     * 查询排班列表（按日期范围与客服筛选）
     */
    public List<StaffSchedule> list(Long staffId, LocalDate startDate, LocalDate endDate) {
        LambdaQueryWrapper<StaffSchedule> wrapper = new LambdaQueryWrapper<>();
        if (staffId != null) {
            wrapper.eq(StaffSchedule::getStaffId, staffId);
        }
        if (startDate != null) {
            wrapper.ge(StaffSchedule::getWorkDate, startDate);
        }
        if (endDate != null) {
            wrapper.le(StaffSchedule::getWorkDate, endDate);
        }
        wrapper.orderByAsc(StaffSchedule::getWorkDate).orderByAsc(StaffSchedule::getStartTime);
        return list(wrapper);
    }

    /**
     * 新增排班（校验时间格式与先后顺序）
     */
    public StaffSchedule create(StaffSchedule schedule) {
        if (schedule.getStaffId() == null) {
            throw new BusinessException(400, "请选择客服");
        }
        if (schedule.getWorkDate() == null) {
            throw new BusinessException(400, "请选择排班日期");
        }
        if (!StringUtils.hasText(schedule.getStartTime()) || !StringUtils.hasText(schedule.getEndTime())) {
            throw new BusinessException(400, "请填写班次起止时间");
        }
        if (toMinutes(schedule.getEndTime()) <= toMinutes(schedule.getStartTime())) {
            throw new BusinessException(400, "结束时间必须晚于开始时间");
        }
        if (!StringUtils.hasText(schedule.getShiftType())) {
            schedule.setShiftType("day");
        }
        schedule.setId(null);
        save(schedule);
        log.info("新增排班: staffId={}, date={}, {}~{}",
                schedule.getStaffId(), schedule.getWorkDate(), schedule.getStartTime(), schedule.getEndTime());
        return schedule;
    }

    /**
     * 今日服务状态：当前是否处于任一班次时间窗内，以及今日班次概览。
     * <p>无班次或不在任何班次时间内 → 视为非服务时间，客户侧展示营业时间并允许留言。
     */
    public Map<String, Object> serviceStatus(LocalDate date) {
        LocalDate target = date != null ? date : LocalDate.now();
        List<StaffSchedule> shifts = list(null, target, target);
        LocalTime now = LocalTime.now();
        int nowMinutes = now.getHour() * 60 + now.getMinute();

        boolean inService = false;
        for (StaffSchedule shift : shifts) {
            int start = toMinutes(shift.getStartTime());
            int end = toMinutes(shift.getEndTime());
            if (nowMinutes >= start && nowMinutes <= end) {
                inService = true;
                break;
            }
        }

        // 营业时间文案：取所有班次的最早开始与最晚结束
        String workHoursText = "-";
        if (!shifts.isEmpty()) {
            List<String> starts = shifts.stream().map(StaffSchedule::getStartTime).sorted().collect(Collectors.toList());
            List<String> ends = shifts.stream().map(StaffSchedule::getEndTime).sorted(Comparator.reverseOrder()).collect(Collectors.toList());
            workHoursText = starts.get(0) + " - " + ends.get(0);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("date", target.toString());
        result.put("inService", inService);
        result.put("workHoursText", workHoursText);
        result.put("shiftCount", shifts.size());
        result.put("staffCount", shifts.stream().map(StaffSchedule::getStaffId).distinct().count());
        result.put("shifts", shifts);
        return result;
    }

    private int toMinutes(String hhmm) {
        try {
            String[] parts = hhmm.split(":");
            int hour = Integer.parseInt(parts[0].trim());
            int minute = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : 0;
            if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
                throw new BusinessException(400, "时间格式应为 HH:mm");
            }
            return Math.min(hour * 60 + minute, MINUTES_PER_DAY);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException(400, "时间格式应为 HH:mm");
        }
    }
}
