package com.minzi.plan.controller;


import com.minzi.common.core.query.R;
import com.minzi.plan.reader.DocumentReaderFactory;
import com.minzi.plan.reader.DocumentReaderStrategy;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.util.List;

@Controller
@Tag(name = "对象存储")
public class DemoController {


    @Autowired
    private DocumentReaderFactory readerFactory;

    @Value("${app.tempPath}")
    private String tempPath;

    @PostMapping("/demo/uploadFile")
    @ResponseBody
    public R uploadFile(@RequestParam(name = "file", required = true) MultipartFile file) throws IOException {
        File dir = new File(tempPath);
        if (!dir.exists()) {
            dir.mkdirs(); // 自动创建多级目录
        }
        // 目标文件
        File dest = new File(dir, file.getOriginalFilename());
        // 写入磁盘
        file.transferTo(dest);
        List<Document> read = readerFactory.read(dest);
        return R.ok().setData(read);
    }
}
