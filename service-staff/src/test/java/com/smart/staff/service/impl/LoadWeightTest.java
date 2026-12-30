package com.smart.staff.service.impl;

import com.smart.staff.entity.Staff;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * I2 动态负载均衡加权分数单元测试（纯函数，无需 Spring 上下文）。
 *
 * <p>公式：weight = (1 / avgResponseTime) × satisfactionScore；
 * avgResponseTime 缺省/非正 → 兜底 30；satisfactionScore 缺省 → 3、负值 → 0。
 */
class LoadWeightTest {

    @Test
    @DisplayName("avgResponseTime 缺省 → 兜底 30，satisfaction 缺省 → 3")
    void defaults_areApplied() {
        Staff s = new Staff();
        // 两个字段都为 null
        double w = StaffServiceImpl.computeLoadWeight(s);
        assertEquals((1.0 / 30.0) * 3.0, w, 1e-9);
    }

    @Test
    @DisplayName("avgResponseTime <= 0 → 兜底 30（防除零）")
    void nonPositiveResponseTime_fallsBackTo30() {
        Staff s = new Staff();
        s.setAvgResponseTime(0.0);
        s.setSatisfactionScore(3.0);
        assertEquals((1.0 / 30.0) * 3.0, StaffServiceImpl.computeLoadWeight(s), 1e-9);

        Staff s2 = new Staff();
        s2.setAvgResponseTime(-5.0);
        s2.setSatisfactionScore(4.0);
        assertEquals((1.0 / 30.0) * 4.0, StaffServiceImpl.computeLoadWeight(s2), 1e-9);
    }

    @Test
    @DisplayName("正常计算：响应越快、满意度越高，权重越大")
    void normalCase_higherWeightForFasterAndHappier() {
        Staff fast = new Staff();
        fast.setAvgResponseTime(10.0);
        fast.setSatisfactionScore(5.0);
        double wFast = StaffServiceImpl.computeLoadWeight(fast); // 0.5

        Staff slow = new Staff();
        slow.setAvgResponseTime(60.0);
        slow.setSatisfactionScore(2.0);
        double wSlow = StaffServiceImpl.computeLoadWeight(slow); // ~0.033

        assertEquals(0.5, wFast, 1e-9);
        assertTrue(wFast > wSlow, "响应快且满意度高的客服权重应更大");
    }

    @Test
    @DisplayName("满意度为负 → 兜底 0")
    void negativeSatisfaction_fallsBackTo0() {
        Staff s = new Staff();
        s.setAvgResponseTime(20.0);
        s.setSatisfactionScore(-1.0);
        assertEquals(0.0, StaffServiceImpl.computeLoadWeight(s), 1e-9);
    }
}
