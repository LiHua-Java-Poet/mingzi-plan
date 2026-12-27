package com.minzi.plan.service.impl;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.minzi.common.core.map.LambdaHashMap;
import com.minzi.common.core.query.R;
import com.minzi.common.utils.DateUtils;
import com.minzi.common.utils.EntityUtils;
import com.minzi.common.utils.StringUtils;
import com.minzi.plan.dao.OssFileLogDao;
import com.minzi.plan.model.entity.OssFileLogEntity;
import com.minzi.plan.model.to.ossFileLog.OssFileLogInfoTo;
import com.minzi.plan.model.to.ossFileLog.OssFileLogListTo;
import com.minzi.plan.model.vo.ossFileLog.OssFileLogSaveVo;
import com.minzi.plan.model.vo.ossFileLog.OssFileLogUpdateVo;
import com.minzi.plan.service.OssFileLogService;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class OssFileLogServiceImpl extends ServiceImpl<OssFileLogDao, OssFileLogEntity> implements OssFileLogService {

    private static final int DEFAULT_FILE_TYPE = 2;

    @Resource
    private OssFileLogService ossFileLogService;

    @Override
    public Wrapper<OssFileLogEntity> getListCondition(Map<String, Object> params) {
        LambdaHashMap<String, Object> lambdaHashMap = new LambdaHashMap<>(params);
        LambdaQueryWrapper<OssFileLogEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.orderByDesc(OssFileLogEntity::getId);

        Object id = lambdaHashMap.get(OssFileLogEntity::getId);
        wrapper.eq(!StringUtils.isEmpty(id), OssFileLogEntity::getId, id);

        Object url = lambdaHashMap.get(OssFileLogEntity::getUrl);
        wrapper.like(!StringUtils.isEmpty(url), OssFileLogEntity::getUrl, url);

        Object name = lambdaHashMap.get(OssFileLogEntity::getName);
        wrapper.like(!StringUtils.isEmpty(name), OssFileLogEntity::getName, name);

        Object fileType = lambdaHashMap.get(OssFileLogEntity::getFileType);
        wrapper.eq(!StringUtils.isEmpty(fileType), OssFileLogEntity::getFileType, fileType);
        return wrapper;
    }

    @Override
    public List<OssFileLogListTo> formatList(List<OssFileLogEntity> list) {
        return list.stream().map(item -> {
            OssFileLogListTo to = new OssFileLogListTo();
            EntityUtils.copySameFields(item, to);
            return to;
        }).collect(Collectors.toList());
    }

    @Override
    public void add(OssFileLogSaveVo ossFileLogSaveVo) {
        R.dataParamsAssert(ossFileLogSaveVo == null, "请求参数不能为空");
        OssFileLogEntity entity = new OssFileLogEntity();
        EntityUtils.copySameFields(ossFileLogSaveVo, entity);
        if (entity.getUrl() == null) entity.setUrl("");
        if (entity.getName() == null) entity.setName("");
        if (entity.getFileType() == null) entity.setFileType(DEFAULT_FILE_TYPE);
        R.dataParamsAssert(!ossFileLogService.save(entity), "日志保存失败，请稍后重试");
    }

    @Override
    public OssFileLogInfoTo formatOne(OssFileLogEntity entity) {
        OssFileLogInfoTo to = new OssFileLogInfoTo();
        EntityUtils.copySameFields(entity, to);
        return to;
    }

    @Override
    public void update(OssFileLogUpdateVo ossFileLogUpdateVo) {
        R.dataParamsAssert(ossFileLogUpdateVo == null || ossFileLogUpdateVo.getId() == null, "日志ID不能为空");
        OssFileLogEntity entity = ossFileLogService.getById(ossFileLogUpdateVo.getId());
        R.dataParamsAssert(entity == null, "日志不存在");
        EntityUtils.copySameFields(ossFileLogUpdateVo, entity);
        R.dataParamsAssert(!ossFileLogService.updateById(entity), "日志更新失败，请稍后重试");
    }

    @Override
    public void delete(String[] ids) {
        R.dataParamsAssert(ids == null || ids.length == 0, "请选择要删除的日志");
        ossFileLogService.update(
                new LambdaUpdateWrapper<OssFileLogEntity>()
                        .set(OssFileLogEntity::getDeleteTime, DateUtils.currentDateTime())
                        .in(OssFileLogEntity::getId, ids)
        );
    }
}
