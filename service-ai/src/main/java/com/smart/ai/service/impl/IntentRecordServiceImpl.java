package com.smart.ai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smart.ai.entity.IntentRecord;
import com.smart.ai.entity.KnowledgeBase;
import com.smart.ai.mapper.IntentRecordMapper;
import com.smart.ai.mapper.KnowledgeBaseMapper;
import com.smart.ai.service.IntentRecordService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 意图识别记录服务实现
 */
@Slf4j
@Service
public class IntentRecordServiceImpl extends ServiceImpl<IntentRecordMapper, IntentRecord> implements IntentRecordService {

    /** 低置信阈值：与 AiServiceImpl 的 I5 低置信自动转人工阈值(0.3)保持一致 */
    private static final double LOW_CONFIDENCE_THRESHOLD = 0.3;

    /** 知识缺口待办：判断某问题是否已被知识库收录（含草稿/待审核，表示已有人处理过） */
    @Autowired
    private KnowledgeBaseMapper knowledgeBaseMapper;

    @Override
    public IntentRecord addRecord(IntentRecord record) {
        this.save(record);
        log.debug("记录意图识别: sessionId={}, intent={}, confidence={}",
                record.getSessionId(), record.getRecognizedIntent(), record.getConfidence());
        return record;
    }

    @Override
    public Map<String, Object> listRecords(long current, long size, String sessionId, String intent, String source) {
        Page<IntentRecord> page = new Page<>(current, size);
        LambdaQueryWrapper<IntentRecord> wrapper = new LambdaQueryWrapper<>();

        if (StringUtils.hasText(sessionId)) {
            wrapper.eq(IntentRecord::getSessionId, sessionId);
        }
        if (StringUtils.hasText(intent)) {
            wrapper.eq(IntentRecord::getRecognizedIntent, intent);
        }
        if (StringUtils.hasText(source)) {
            wrapper.eq(IntentRecord::getSource, source);
        }

        wrapper.orderByDesc(IntentRecord::getCreateTime);
        Page<IntentRecord> result = this.page(page, wrapper);

        Map<String, Object> map = new HashMap<>();
        map.put("current", result.getCurrent());
        map.put("size", result.getSize());
        map.put("total", result.getTotal());
        map.put("pages", result.getPages());
        map.put("records", result.getRecords());
        return map;
    }

    @Override
    public List<IntentRecord> getRecordsBySessionId(String sessionId) {
        LambdaQueryWrapper<IntentRecord> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(IntentRecord::getSessionId, sessionId)
                .orderByAsc(IntentRecord::getCreateTime);
        return this.list(wrapper);
    }

    @Override
    public Map<String, Object> getTransferStats(String startDate, String endDate) {
        LambdaQueryWrapper<IntentRecord> wrapper = new LambdaQueryWrapper<>();

        if (StringUtils.hasText(startDate)) {
            wrapper.ge(IntentRecord::getCreateTime, startDate);
        }
        if (StringUtils.hasText(endDate)) {
            wrapper.le(IntentRecord::getCreateTime, endDate + " 23:59:59");
        }

        List<IntentRecord> records = this.list(wrapper);

        long total = records.size();
        long transferred = records.stream()
                .filter(r -> r.getIsTransferredToHuman() != null && r.getIsTransferredToHuman() == 1)
                .count();

        double transferRate = total > 0
                ? new BigDecimal(transferred * 100.0 / total).setScale(2, RoundingMode.HALF_UP).doubleValue()
                : 0.0;

        // 按意图统计
        Map<String, Long> intentCount = new HashMap<>();
        for (IntentRecord r : records) {
            String key = r.getRecognizedIntent() != null ? r.getRecognizedIntent() : "unknown";
            intentCount.merge(key, 1L, Long::sum);
        }

        // 计算平均置信度
        double avgConfidence = records.stream()
                .filter(r -> r.getConfidence() != null)
                .mapToDouble(r -> r.getConfidence().doubleValue())
                .average()
                .orElse(0.0);
        avgConfidence = new BigDecimal(avgConfidence).setScale(4, RoundingMode.HALF_UP).doubleValue();

        Map<String, Object> stats = new HashMap<>();
        stats.put("totalRecords", total);
        stats.put("transferredCount", transferred);
        stats.put("transferRate", transferRate);
        stats.put("avgConfidence", avgConfidence);
        stats.put("intentDistribution", intentCount);

        return stats;
    }

    @Override
    public Map<String, Object> sourceStats(String startDate, String endDate) {
        LambdaQueryWrapper<IntentRecord> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(startDate)) {
            wrapper.ge(IntentRecord::getCreateTime, startDate);
        }
        if (StringUtils.hasText(endDate)) {
            wrapper.le(IntentRecord::getCreateTime, endDate + " 23:59:59");
        }
        List<IntentRecord> records = this.list(wrapper);

        long total = records.size();
        long llm = countBySource(records, "LLM");
        long tfidf = countBySource(records, "TFIDF");
        long none = countBySource(records, "NONE");
        long transferred = records.stream()
                .filter(r -> r.getIsTransferredToHuman() != null && r.getIsTransferredToHuman() == 1)
                .count();

        Map<String, Object> stats = new HashMap<>();
        stats.put("total", total);
        stats.put("llmCount", llm);
        stats.put("tfidfCount", tfidf);
        stats.put("noneCount", none);
        stats.put("transferredCount", transferred);
        stats.put("llmRate", percent(llm, total));
        stats.put("tfidfRate", percent(tfidf, total));
        stats.put("transferRate", percent(transferred, total));
        return stats;
    }

    @Override
    public Map<String, Object> getMisjudgeStats(String startDate, String endDate) {
        LambdaQueryWrapper<IntentRecord> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(startDate)) {
            wrapper.ge(IntentRecord::getCreateTime, startDate);
        }
        if (StringUtils.hasText(endDate)) {
            wrapper.le(IntentRecord::getCreateTime, endDate + " 23:59:59");
        }
        List<IntentRecord> records = this.list(wrapper);

        long total = records.size();
        long transferred = 0;
        long lowConfidence = 0;
        long misjudged = 0;
        double confSum = 0.0;
        long confCnt = 0;
        // source -> [total, misjudged(去重), transferred, lowConfidence]
        Map<String, long[]> bySource = new LinkedHashMap<>();

        for (IntentRecord r : records) {
            boolean isTransferred = r.getIsTransferredToHuman() != null && r.getIsTransferredToHuman() == 1;
            boolean hasConf = r.getConfidence() != null;
            double conf = hasConf ? r.getConfidence().doubleValue() : -1.0;
            boolean isLow = hasConf && conf < LOW_CONFIDENCE_THRESHOLD;
            // 疑似误判 = 转人工 或 低置信（同一条只计一次）
            boolean isMisjudged = isTransferred || isLow;

            if (isTransferred) transferred++;
            if (isLow) lowConfidence++;
            if (isMisjudged) misjudged++;
            if (hasConf) {
                confSum += conf;
                confCnt++;
            }

            String src = r.getSource() == null ? "UNKNOWN" : r.getSource();
            long[] agg = bySource.computeIfAbsent(src, k -> new long[4]);
            agg[0]++;
            if (isMisjudged) agg[1]++;
            if (isTransferred) agg[2]++;
            if (isLow) agg[3]++;
        }

        Map<String, Object> bySourceOut = new LinkedHashMap<>();
        for (Map.Entry<String, long[]> e : bySource.entrySet()) {
            long[] a = e.getValue();
            Map<String, Object> m = new HashMap<>();
            m.put("total", a[0]);
            m.put("estimatedMisjudgeCount", a[1]);
            m.put("transferredCount", a[2]);
            m.put("lowConfidenceCount", a[3]);
            m.put("estimatedMisjudgeRate", percent(a[1], a[0]));
            bySourceOut.put(e.getKey(), m);
        }

        double avgConfidence = confCnt > 0
                ? new BigDecimal(confSum / confCnt).setScale(4, RoundingMode.HALF_UP).doubleValue()
                : 0.0;

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("total", total);
        stats.put("transferredCount", transferred);
        stats.put("transferRate", percent(transferred, total));
        stats.put("lowConfidenceCount", lowConfidence);
        stats.put("lowConfidenceRate", percent(lowConfidence, total));
        stats.put("estimatedMisjudgeCount", misjudged);
        stats.put("estimatedMisjudgeRate", percent(misjudged, total));
        stats.put("avgConfidence", avgConfidence);
        stats.put("lowConfidenceThreshold", LOW_CONFIDENCE_THRESHOLD);
        stats.put("bySource", bySourceOut);
        stats.put("note", "intent_record 无人工标注真值，误判率以「转人工 或 置信度<0.3」为代理口径估算，仅供 I5 质量监控参考");
        return stats;
    }

    @Override
    public Map<String, Object> unknownQuestions(long current, long size) {
        QueryWrapper<IntentRecord> wrapper = new QueryWrapper<>();
        wrapper.eq("recognized_intent", "unknown")
                .select("customer_message AS question", "COUNT(*) AS count", "MAX(create_time) AS last_time")
                .groupBy("customer_message")
                .orderByDesc("count");

        Page<Map<String, Object>> page = new Page<>(current, size);
        Page<Map<String, Object>> result = getBaseMapper().selectMapsPage(page, wrapper);

        // 知识缺口待办：标注每条缺口是否已被知识库收录（草稿/待审核也算已处理），
        // 便于管理员区分"真待办"与"已补充过"的问题。
        List<Map<String, Object>> records = result.getRecords();
        if (!records.isEmpty()) {
            Set<String> knownQuestions = loadKnownQuestions();
            for (Map<String, Object> record : records) {
                Object question = record.get("question");
                record.put("added", question != null && knownQuestions.contains(normalizeQuestion(String.valueOf(question))));
            }
        }

        Map<String, Object> map = new HashMap<>();
        map.put("current", result.getCurrent());
        map.put("size", result.getSize());
        map.put("total", result.getTotal());
        map.put("pages", result.getPages());
        map.put("records", records);
        return map;
    }

    /** 知识库已收录的问题集合（统一小写去空白，容忍标点/空格差异） */
    private Set<String> loadKnownQuestions() {
        Set<String> known = new HashSet<>();
        try {
            for (KnowledgeBase kb : knowledgeBaseMapper.selectList(null)) {
                if (StringUtils.hasText(kb.getQuestion())) {
                    known.add(normalizeQuestion(kb.getQuestion()));
                }
            }
        } catch (Exception e) {
            log.warn("加载知识库问题集合失败，缺口标记降级为未补充: {}", e.getMessage());
        }
        return known;
    }

    /** 归一化问题文本：去空白 + 去常见标点 + 转小写 */
    private String normalizeQuestion(String text) {
        if (text == null) {
            return "";
        }
        return text.replaceAll("[\\s，。？！、,.?!;；:：\"'“”‘’()（）]", "")
                .toLowerCase(Locale.ROOT);
    }

    private static long countBySource(List<IntentRecord> records, String source) {
        return records.stream().filter(r -> source.equals(r.getSource())).count();
    }

    private static double percent(long n, long total) {
        if (total == 0) {
            return 0.0;
        }
        return new BigDecimal(n * 100.0 / total).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }
}