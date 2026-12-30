package com.smart.ai.retrieval;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smart.ai.entity.KnowledgeBase;
import com.smart.ai.mapper.KnowledgeBaseMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 创新点 I3（混合检索 RAG）第一步：TF-IDF 向量索引。
 *
 * <h3>为什么要做索引</h3>
 * 改造前 {@code AiServiceImpl} 每次查询都要对全部知识条目重新分词、重算 DF/IDF（O(N×M)），
 * 知识库一大就明显拖慢响应。本服务在应用就绪时一次性预构建索引并写入 Redis，
 * 之后每次查询只做「查询向量化 + 与文档向量点积」，复杂度降到 O(词表大小)。
 *
 * <h3>分词策略（无第三方分词库依赖）</h3>
 * 项目没有引入 IK / HanLP / jieba 等分词库，故采用中文短文本检索的经典做法 ——
 * <b>字符级 bigram（二元文法）</b>：把「如何重置密码」拆成「如何/何重/重置/置密/密码」。
 * 优点是不依赖词典即可覆盖未登录词（如「退费」），对客服场景的短问句效果稳定。
 * 改造前还会把「按标点切出的整段」也当成一个词（如整串「如何重置密码」），
 * 这种长串在用户问句里几乎永不命中，只会白白拉大文档向量的模长、压低余弦相似度，
 * 本实现已去掉该特征，只保留 bigram 与英文/数字整词。
 *
 * <h3>降级设计</h3>
 * Redis 不可用（未注入 / 连不上 / 序列化异常）时，索引退化为纯内存构建，
 * 功能完全不受影响，只是失去跨实例共享能力。任何异常都不阻断应用启动。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeIndexService {

    private final KnowledgeBaseMapper knowledgeBaseMapper;
    private final StringRedisTemplate stringRedisTemplate;

    // ==================== Redis 键位 ====================
    /** IDF 表：field=词，value=idf。全局一份。 */
    private static final String KEY_IDF = "scs:ai:kb:idf";
    /** 单个文档的 TF-IDF 向量：field=词，value=权重（已 L2 归一化）。 */
    private static final String KEY_DOC_PREFIX = "scs:ai:kb:doc:";
    /** 已索引的知识条目 ID 集合。 */
    private static final String KEY_DOCS = "scs:ai:kb:docs";
    /** 索引元信息：docCount / builtAt / maxUpdateTime，用于判断 Redis 里的索引是否过期。 */
    private static final String KEY_META = "scs:ai:kb:meta";

    // ==================== 分词正则 ====================
    /** 连续中文串。 */
    private static final Pattern CJK_SEQ = Pattern.compile("[\\u4e00-\\u9fa5]+");
    /** 连续英文/数字串（已统一转小写）。 */
    private static final Pattern ASCII_SEQ = Pattern.compile("[a-z0-9]+");

    /** 客服场景高频无意义词，参与计算只会稀释向量。 */
    private static final Set<String> STOP_WORDS = Set.of(
            "的", "了", "是", "在", "我", "有", "和", "就", "不", "人", "都", "一", "一个",
            "上", "也", "很", "到", "说", "要", "去", "你", "会", "着", "没有", "看", "好",
            "自己", "这", "那", "吗", "呢", "吧", "啊", "怎么", "如何", "什么", "请问",
            "可以", "能否", "谢谢", "麻烦", "一下"
    );

    // ==================== 内存索引 ====================
    /** 文档向量（已 L2 归一化）：知识ID → (词 → 权重)。 */
    private final Map<Long, Map<String, Double>> docVectors = new ConcurrentHashMap<>();
    /** 文档原文，避免命中后还要回查数据库。 */
    private final Map<Long, KnowledgeBase> docMap = new ConcurrentHashMap<>();
    /** 全局 IDF 表。 */
    private final Map<String, Double> idf = new ConcurrentHashMap<>();

    private volatile Instant builtAt;
    private volatile int docCount;
    private volatile boolean loadedFromRedis;

    /**
     * 应用就绪后再构建索引：此时 MySQL / Redis 的依赖已就绪，
     * 避免 @PostConstruct 阶段因依赖未ready导致首次构建失败。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        try {
            if (loadFromRedis()) {
                log.info("I3 混合检索索引已从 Redis 加载，docs={}, terms={}", docCount, idf.size());
                return;
            }
            rebuild();
        } catch (Exception e) {
            // 索引构建失败不能拖垮服务：上层会降级到原有的逐次计算逻辑
            log.error("I3 混合检索索引初始化失败，将降级为无索引检索。cause={}", e.getMessage(), e);
        }
    }

    /**
     * 重建索引：从数据库全量加载启用的知识条目 → 计算 IDF 与各文档向量 → 写入 Redis。
     * 知识条目增删改后应调用此方法刷新。
     */
    public void rebuild() {
        List<KnowledgeBase> docs = loadEnabledKnowledge();
        if (docs.isEmpty()) {
            log.warn("知识库为空，跳过索引构建");
            docVectors.clear();
            docMap.clear();
            idf.clear();
            docCount = 0;
            return;
        }

        // 第一遍：分词 + 统计 DF + 暂存每条文档的 TF
        Map<String, Integer> df = new HashMap<>();
        Map<Long, Map<String, Double>> docTfList = new HashMap<>();
        Map<Long, KnowledgeBase> newDocMap = new HashMap<>();

        for (KnowledgeBase kb : docs) {
            List<String> tokens = tokenize(docText(kb));
            if (tokens.isEmpty()) {
                continue;
            }
            Map<String, Double> tf = computeTf(tokens);
            docTfList.put(kb.getId(), tf);
            newDocMap.put(kb.getId(), kb);
            // DF 按「文档」计数，同一文档内重复出现的词只算一次
            for (String term : tf.keySet()) {
                df.merge(term, 1, Integer::sum);
            }
        }

        if (docTfList.isEmpty()) {
            log.warn("知识库条目分词后全部为空，索引未构建");
            return;
        }

        // 第二遍：算 IDF
        int total = docTfList.size();
        Map<String, Double> newIdf = new HashMap<>();
        for (Map.Entry<String, Integer> e : df.entrySet()) {
            newIdf.put(e.getKey(), Math.log((double) (total + 1) / (e.getValue() + 1)) + 1);
        }

        // 第三遍：文档 TF × IDF，再 L2 归一化（归一化后，点积即余弦相似度）
        Map<Long, Map<String, Double>> newVectors = new HashMap<>();
        for (Map.Entry<Long, Map<String, Double>> e : docTfList.entrySet()) {
            Map<String, Double> tfidf = new HashMap<>();
            for (Map.Entry<String, Double> t : e.getValue().entrySet()) {
                tfidf.put(t.getKey(), t.getValue() * newIdf.getOrDefault(t.getKey(), defaultIdf(total)));
            }
            normalize(tfidf);
            newVectors.put(e.getKey(), tfidf);
        }

        // 原子替换
        docVectors.clear();
        docVectors.putAll(newVectors);
        docMap.clear();
        docMap.putAll(newDocMap);
        idf.clear();
        idf.putAll(newIdf);
        docCount = total;
        builtAt = Instant.now();
        loadedFromRedis = false;

        log.info("I3 混合检索索引构建完成，docs={}, terms={}", docCount, idf.size());
        saveToRedis();
    }

    /**
     * 向量召回：把查询转成 TF-IDF 向量，与全部文档向量做点积（等价于余弦相似度），
     * 按分数降序返回，并过滤掉低于阈值的条目。
     *
     * @param query     用户问题
     * @param topN      最多返回条数
     * @param threshold 相似度下限，低于此值的条目不进入候选（0 表示不过滤）
     * @return 候选列表，按分数降序；索引不可用时返回空列表（由上层降级）
     */
    public List<ScoredKnowledge> recall(String query, int topN, double threshold) {
        if (docVectors.isEmpty() || query == null || query.isBlank()) {
            return List.of();
        }

        List<String> qTokens = tokenize(query);
        if (qTokens.isEmpty()) {
            return List.of();
        }

        // 查询向量：TF × IDF 后归一化。未登录词（OOV）按 df=0 处理，即取最大 IDF
        Map<String, Double> qTf = computeTf(qTokens);
        Map<String, Double> qVec = new HashMap<>();
        for (Map.Entry<String, Double> t : qTf.entrySet()) {
            qVec.put(t.getKey(), t.getValue() * idf.getOrDefault(t.getKey(), defaultIdf(Math.max(docCount, 1))));
        }
        normalize(qVec);
        if (qVec.isEmpty()) {
            return List.of();
        }

        List<ScoredKnowledge> scored = new ArrayList<>();
        for (Map.Entry<Long, Map<String, Double>> e : docVectors.entrySet()) {
            double score = dotProduct(qVec, e.getValue());
            if (score <= 0) {
                continue;
            }
            if (threshold > 0 && score < threshold) {
                continue;
            }
            KnowledgeBase kb = docMap.get(e.getKey());
            if (kb != null) {
                scored.add(new ScoredKnowledge(kb, score));
            }
        }

        scored.sort(Comparator.comparingDouble(ScoredKnowledge::score).reversed());
        return scored.size() <= topN ? scored : new ArrayList<>(scored.subList(0, topN));
    }

    /** 索引是否可用（已构建且至少有一条文档）。调用方据此决定是否回退到无索引检索。 */
    public boolean isReady() {
        return !docVectors.isEmpty() && !idf.isEmpty();
    }

    /** 索引状态，供健康检查与答辩演示查看。 */
    public Map<String, Object> stats() {
        Map<String, Object> m = new HashMap<>();
        m.put("docCount", docCount);
        m.put("termCount", idf.size());
        m.put("builtAt", builtAt == null ? null : builtAt.toString());
        m.put("fromRedis", loadedFromRedis);
        return m;
    }

    // ==================== 分词 / 向量计算 ====================

    /**
     * 分词：英文与数字按连续串成词，中文按 bigram 切分，单字中文单独保留。
     * 注意不保留「按标点切出的整段」——该特征在短查询中几乎不可能命中，
     * 只会拉大文档向量模长从而压低相似度，改造前正是因此损失了召回率。
     */
    public List<String> tokenize(String text) {
        if (text == null || text.isBlank()) {
            return new ArrayList<>();
        }
        String s = text.toLowerCase(Locale.ROOT);
        List<String> tokens = new ArrayList<>();

        Matcher ascii = ASCII_SEQ.matcher(s);
        while (ascii.find()) {
            String w = ascii.group();
            if (!STOP_WORDS.contains(w)) {
                tokens.add(w);
            }
        }

        Matcher cjk = CJK_SEQ.matcher(s);
        while (cjk.find()) {
            String seg = cjk.group();
            if (seg.length() == 1) {
                if (!STOP_WORDS.contains(seg)) {
                    tokens.add(seg);
                }
                continue;
            }
            for (int i = 0; i < seg.length() - 1; i++) {
                String bi = seg.substring(i, i + 2);
                if (!STOP_WORDS.contains(bi)) {
                    tokens.add(bi);
                }
            }
        }
        return tokens;
    }

    /** 文档文本 = 标准问法 + 关键词（关键词是人工标注的强信号，必须参与建索引）。 */
    private String docText(KnowledgeBase kb) {
        String q = kb.getQuestion() == null ? "" : kb.getQuestion();
        String k = kb.getKeywords() == null ? "" : kb.getKeywords();
        return (q + " " + k).trim();
    }

    /** 词频归一化：count / 总词数。 */
    private Map<String, Double> computeTf(List<String> tokens) {
        Map<String, Double> tf = new HashMap<>();
        for (String t : tokens) {
            tf.merge(t, 1.0, Double::sum);
        }
        int total = tokens.size();
        if (total > 0) {
            tf.replaceAll((k, v) -> v / total);
        }
        return tf;
    }

    /** 未登录词的默认 IDF：等价于 df=0 时的取值 log((N+1)/(0+1)) + 1。 */
    private double defaultIdf(int totalDocs) {
        return Math.log((double) (totalDocs + 1) / 1) + 1;
    }

    /** 原地 L2 归一化。 */
    private void normalize(Map<String, Double> vec) {
        double sum = 0.0;
        for (double v : vec.values()) {
            sum += v * v;
        }
        double norm = Math.sqrt(sum);
        if (norm > 0) {
            vec.replaceAll((k, v) -> v / norm);
        }
    }

    /** 两个已归一化向量的点积，等价于余弦相似度。 */
    private double dotProduct(Map<String, Double> a, Map<String, Double> b) {
        // 遍历较小的向量，减少查找次数
        Map<String, Double> small = a.size() <= b.size() ? a : b;
        Map<String, Double> large = a.size() <= b.size() ? b : a;
        double sum = 0.0;
        for (Map.Entry<String, Double> e : small.entrySet()) {
            Double v = large.get(e.getKey());
            if (v != null) {
                sum += e.getValue() * v;
            }
        }
        return sum;
    }

    // ==================== Redis 持久化 ====================

    /** 尝试从 Redis 加载索引；Redis 不可用或索引已过期时返回 false，由调用方重建。 */
    private boolean loadFromRedis() {
        try {
            Map<Object, Object> meta = stringRedisTemplate.opsForHash().entries(KEY_META);
            if (meta.isEmpty()) {
                return false;
            }
            String redisDocCount = str(meta.get("docCount"));
            String redisMaxUpdate = str(meta.get("maxUpdateTime"));
            if (redisDocCount == null) {
                return false;
            }
            // 与数据库当前状态比对，不一致说明知识库已被修改，索引过期
            List<KnowledgeBase> docs = loadEnabledKnowledge();
            if (docs.size() != Integer.parseInt(redisDocCount)) {
                log.info("I3 索引已过期（文档数 {} != {}），将重建", redisDocCount, docs.size());
                return false;
            }
            if (!Objects.equals(maxUpdateTime(docs), redisMaxUpdate)) {
                log.info("I3 索引已过期（知识条目有更新），将重建");
                return false;
            }

            Map<Object, Object> idfRaw = stringRedisTemplate.opsForHash().entries(KEY_IDF);
            if (idfRaw.isEmpty()) {
                return false;
            }
            Map<String, Double> newIdf = new HashMap<>();
            for (Map.Entry<Object, Object> e : idfRaw.entrySet()) {
                newIdf.put(String.valueOf(e.getKey()), Double.parseDouble(String.valueOf(e.getValue())));
            }

            Set<String> idSet = stringRedisTemplate.opsForSet().members(KEY_DOCS);
            if (idSet == null || idSet.isEmpty()) {
                return false;
            }
            Map<Long, Map<String, Double>> newVectors = new HashMap<>();
            Map<Long, KnowledgeBase> newDocMap = new HashMap<>();
            Map<Long, KnowledgeBase> byId = new HashMap<>();
            for (KnowledgeBase kb : docs) {
                byId.put(kb.getId(), kb);
            }
            for (String idStr : idSet) {
                Long id = Long.parseLong(idStr);
                Map<Object, Object> vecRaw = stringRedisTemplate.opsForHash().entries(KEY_DOC_PREFIX + id);
                if (vecRaw.isEmpty()) {
                    continue;
                }
                Map<String, Double> vec = new HashMap<>();
                for (Map.Entry<Object, Object> e : vecRaw.entrySet()) {
                    vec.put(String.valueOf(e.getKey()), Double.parseDouble(String.valueOf(e.getValue())));
                }
                newVectors.put(id, vec);
                KnowledgeBase kb = byId.get(id);
                if (kb != null) {
                    newDocMap.put(id, kb);
                }
            }
            if (newVectors.isEmpty()) {
                return false;
            }

            docVectors.clear();
            docVectors.putAll(newVectors);
            docMap.clear();
            docMap.putAll(newDocMap);
            idf.clear();
            idf.putAll(newIdf);
            docCount = newVectors.size();
            loadedFromRedis = true;
            String builtAtStr = str(meta.get("builtAt"));
            builtAt = builtAtStr == null ? Instant.now() : Instant.parse(builtAtStr);
            return true;
        } catch (Exception e) {
            log.warn("I3 从 Redis 加载索引失败，将改用数据库重建。cause={}", e.getMessage());
            return false;
        }
    }

    /** 把内存索引写入 Redis。任何失败都只记录告警，不影响内存索引继续提供服务。 */
    private void saveToRedis() {
        try {
            Map<String, String> idfStr = new HashMap<>();
            for (Map.Entry<String, Double> e : idf.entrySet()) {
                idfStr.put(e.getKey(), String.valueOf(e.getValue()));
            }
            stringRedisTemplate.delete(KEY_IDF);
            stringRedisTemplate.opsForHash().putAll(KEY_IDF, idfStr);

            stringRedisTemplate.delete(KEY_DOCS);
            Set<String> ids = new HashSet<>();
            for (Map.Entry<Long, Map<String, Double>> e : docVectors.entrySet()) {
                String idStr = String.valueOf(e.getKey());
                ids.add(idStr);
                Map<String, String> vecStr = new HashMap<>();
                for (Map.Entry<String, Double> t : e.getValue().entrySet()) {
                    vecStr.put(t.getKey(), String.valueOf(t.getValue()));
                }
                stringRedisTemplate.delete(KEY_DOC_PREFIX + idStr);
                stringRedisTemplate.opsForHash().putAll(KEY_DOC_PREFIX + idStr, vecStr);
            }
            if (!ids.isEmpty()) {
                stringRedisTemplate.opsForSet().add(KEY_DOCS, ids.toArray(new String[0]));
            }

            Map<String, String> meta = new HashMap<>();
            meta.put("docCount", String.valueOf(docCount));
            meta.put("builtAt", builtAt.toString());
            meta.put("maxUpdateTime", String.valueOf(maxUpdateTime(loadEnabledKnowledge())));
            stringRedisTemplate.delete(KEY_META);
            stringRedisTemplate.opsForHash().putAll(KEY_META, meta);
            log.info("I3 混合检索索引已写入 Redis，docs={}, terms={}", docCount, idf.size());
        } catch (Exception e) {
            log.warn("I3 索引写入 Redis 失败，将仅使用内存索引。cause={}", e.getMessage());
        }
    }

    private List<KnowledgeBase> loadEnabledKnowledge() {
        LambdaQueryWrapper<KnowledgeBase> wrapper = new LambdaQueryWrapper<>();
        // 仅「已启用 + 已发布」的知识进入检索索引：草稿/待审核条目不得被 AI 答出
        wrapper.eq(KnowledgeBase::getStatus, 1)
                .eq(KnowledgeBase::getReviewStatus, "published");
        return knowledgeBaseMapper.selectList(wrapper);
    }

    /** 知识条目中最大的 update_time，作为索引新鲜度指纹。 */
    private String maxUpdateTime(List<KnowledgeBase> docs) {
        String max = "";
        for (KnowledgeBase kb : docs) {
            if (kb.getUpdateTime() != null) {
                String v = kb.getUpdateTime().toString();
                if (v.compareTo(max) > 0) {
                    max = v;
                }
            }
        }
        return max;
    }

    private String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }
}
