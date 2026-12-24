package com.minzi.plan.controller;
import com.minzi.common.core.query.PageUtils;
import com.minzi.common.core.query.R;
import com.minzi.plan.model.to.document.DocumentInfoTo;
import com.minzi.plan.model.to.document.DocumentListTo;
import com.minzi.plan.model.vo.document.DocumentSaveVo;
import com.minzi.plan.model.vo.document.DocumentUpdateVo;
import com.minzi.plan.service.DocumentService;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import jakarta.annotation.Resource;
import java.util.List;
import java.util.Map;
@RestController
@RequestMapping("/app/document")
public class DocumentController {
    @Resource
    private DocumentService documentService;
    @GetMapping("/list")
    public R list(@RequestParam Map<String, Object> params) {
        if (StringUtils.isEmpty(params.get("page"))) {
            List<DocumentListTo> all = documentService.all(params);
            return R.ok().setData(all);
        }
        PageUtils pageUtils = documentService.queryPage(params);
        return R.ok().setData(pageUtils);
    }
    @GetMapping("/folderList")
    public R folderList(@RequestParam Map<String, Object> params) {
        List<DocumentListTo> fileListTos = documentService.folderList(params);
        return R.ok().setData(fileListTos);
    }
    @GetMapping("/info")
    public R info(@RequestParam Long id) {
        DocumentInfoTo one = documentService.getOne(id);
        return R.ok().setData(one);
    }
    @PostMapping("/save")
    public R save(@RequestBody DocumentSaveVo vo) {
        documentService.add(vo);
        return R.ok();
    }
    @PostMapping("/update")
    public R update(@RequestBody DocumentUpdateVo vo) {
        documentService.update(vo);
        return R.ok();
    }
    @PostMapping("/saveDocument")
    public R saveDocument(@RequestBody DocumentUpdateVo vo) {
        documentService.saveDocument(vo);
        return R.ok();
    }
    @Operation(summary = "删除文件")
    @PostMapping("/delete")
    public R delete(@RequestBody String[] ids) {
        documentService.delete(ids);
        return R.ok();
    }
}
