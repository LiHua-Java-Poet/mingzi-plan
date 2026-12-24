package com.minzi.plan.service;

import com.minzi.common.core.service.BaseService;
import com.minzi.plan.model.entity.DocumentEntity;
import com.minzi.plan.model.to.document.DocumentInfoTo;
import com.minzi.plan.model.to.document.DocumentListTo;
import com.minzi.plan.model.vo.document.DocumentSaveVo;
import com.minzi.plan.model.vo.document.DocumentUpdateVo;

import java.util.List;
import java.util.Map;


public interface DocumentService extends BaseService<DocumentEntity,DocumentListTo,DocumentInfoTo, DocumentSaveVo, DocumentUpdateVo> {

    /**
     * 保存文档
     * @param vo 上传的文档内容
     */
    void saveDocument(DocumentUpdateVo vo);

    /**
     * 获取到文件夹目录
     * @param params
     */
    List<DocumentListTo> folderList(Map<String, Object> params);
}