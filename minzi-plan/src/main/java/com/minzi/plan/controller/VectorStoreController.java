package com.minzi.plan.controller;

import com.minzi.common.core.query.R;
import com.minzi.plan.model.vo.vector.VectorAddVo;
import com.minzi.plan.service.VectorStoreService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/app/ai/vector")
@Tag(name = "向量数据库")
public class VectorStoreController {

    private final VectorStoreService vectorStoreService;

    public VectorStoreController(VectorStoreService vectorStoreService) {
        this.vectorStoreService = vectorStoreService;
    }

    @PostMapping("/add")
    @Operation(summary = "将文本向量化并写入 PostgreSQL")
    public R add(@RequestBody VectorAddVo vo) {
        return R.ok().setData(vectorStoreService.add(vo));
    }

    @GetMapping("/search")
    @Operation(summary = "按语义相似度检索向量")
    public R search(@RequestParam String query,
                    @RequestParam(required = false) Integer topK,
                    @RequestParam(required = false) Double similarityThreshold) {
        return R.ok().setData(vectorStoreService.search(query, topK, similarityThreshold));
    }

    @PostMapping("/delete")
    @Operation(summary = "按向量ID删除")
    public R delete(@RequestBody List<String> ids) {
        return R.ok().setData(vectorStoreService.delete(ids));
    }
}
