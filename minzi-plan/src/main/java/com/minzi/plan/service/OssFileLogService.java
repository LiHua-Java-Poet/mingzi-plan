package com.minzi.plan.service;

import com.minzi.common.core.service.BaseService;
import com.minzi.plan.model.entity.OssFileLogEntity;
import com.minzi.plan.model.to.ossFileLog.OssFileLogInfoTo;
import com.minzi.plan.model.to.ossFileLog.OssFileLogListTo;
import com.minzi.plan.model.vo.ossFileLog.OssFileLogSaveVo;
import com.minzi.plan.model.vo.ossFileLog.OssFileLogUpdateVo;

public interface OssFileLogService extends BaseService<OssFileLogEntity, OssFileLogListTo, OssFileLogInfoTo, OssFileLogSaveVo, OssFileLogUpdateVo> {
}
