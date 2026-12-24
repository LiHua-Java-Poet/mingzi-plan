package com.minzi.plan.service;

import com.minzi.common.core.query.R;
import com.minzi.plan.model.vo.vector.VectorAddVo;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 基于 Spring AI VectorStore 的向量知识存取服务。
 */
@Service
public class VectorStoreService {

    private static final int MAX_CONTENT_LENGTH = 20000;
    private static final int MAX_TOP_K = 20;
    private static final String APPLICATION = "minzi-plan";

    private final VectorStore vectorStore;

    public VectorStoreService(VectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    public Map<String, Object> add(VectorAddVo vo) {
        R.dataParamsAssert(vo == null, "请求参数不能为空");
        String content = vo.getContent() == null ? "" : vo.getContent().trim();
        R.dataParamsAssert(content.isEmpty(), "文本内容不能为空");
        R.dataParamsAssert(content.length() > MAX_CONTENT_LENGTH, "文本内容不能超过 " + MAX_CONTENT_LENGTH + " 个字符");

        Map<String, Object> metadata = new LinkedHashMap<>();
        if (vo.getMetadata() != null) {
            metadata.putAll(vo.getMetadata());
        }
        // 服务端字段覆盖客户端同名值，避免调用方伪造来源或创建时间。
        metadata.put("application", APPLICATION);
        metadata.put("source", StringUtils.hasText(vo.getSource()) ? vo.getSource().trim() : "manual");
        if (StringUtils.hasText(vo.getTitle())) {
            metadata.put("title", vo.getTitle().trim());
        }
        metadata.put("createdAt", Instant.now().toString());

        String id = UUID.randomUUID().toString();
        Document document = Document.builder().id(id).text(content).metadata(metadata).build();
        vectorStore.add(List.of(document));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        result.put("contentLength", content.length());
        result.put("metadata", metadata);
        return result;
    }

    public List<Map<String, Object>> search(String query, Integer topK, Double similarityThreshold) {
        R.dataParamsAssert(query == null || query.isBlank(), "查询内容不能为空");
        int limit = topK == null ? 5 : topK;
        R.dataParamsAssert(limit <= 0, "topK 必须大于 0");
        limit = Math.min(limit, MAX_TOP_K);
        double threshold = similarityThreshold == null ? 0.5D : similarityThreshold;
        R.dataParamsAssert(threshold < 0.0D || threshold > 1.0D, "相似度阈值必须在 0 到 1 之间");

        SearchRequest request = SearchRequest.builder()
                .query(query.trim())
                .topK(limit)
                .similarityThreshold(threshold)
                .build();
        List<Document> documents = vectorStore.similaritySearch(request);
        List<Map<String, Object>> results = new ArrayList<>();
        if (documents != null) {
            for (Document document : documents) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", document.getId());
                item.put("content", document.getText());
                item.put("metadata", document.getMetadata());
                item.put("score", document.getScore());
                results.add(item);
            }
        }
        return results;
    }

    public Map<String, Object> delete(List<String> ids) {
        R.dataParamsAssert(ids == null || ids.isEmpty(), "请选择要删除的向量");
        List<String> validIds = new ArrayList<>();
        for (String id : ids) {
            R.dataParamsAssert(!StringUtils.hasText(id), "向量ID不能为空");
            validIds.add(id.trim());
        }
        vectorStore.delete(validIds);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("deleted", validIds.size());
        result.put("ids", validIds);
        return result;
    }
}
