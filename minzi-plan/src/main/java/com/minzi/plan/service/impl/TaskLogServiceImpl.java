package com.minzi.plan.service.impl;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.minzi.common.core.map.LambdaHashMap;
import com.minzi.common.core.model.AnnexFile;
import com.minzi.common.core.query.R;
import com.minzi.common.core.tools.EntityAct;
import com.minzi.common.core.tools.UserContext;
import com.minzi.common.utils.DateUtils;
import com.minzi.common.utils.EntityUtils;
import com.minzi.common.utils.StringUtils;
import com.minzi.plan.dao.TaskDao;
import com.minzi.plan.dao.TaskLogDao;
import com.minzi.plan.model.entity.TaskEntity;
import com.minzi.plan.model.entity.TaskLogEntity;
import com.minzi.plan.model.to.taskLog.TaskLogInfoTo;
import com.minzi.plan.model.to.taskLog.TaskLogListTo;
import com.minzi.plan.model.vo.taskLog.TaskLogSaveVo;
import com.minzi.plan.model.vo.taskLog.TaskLogUpdateVo;
import com.minzi.plan.service.TaskLogService;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class TaskLogServiceImpl extends ServiceImpl<TaskLogDao, TaskLogEntity> implements TaskLogService {

    @Resource
    private TaskLogService taskLogService;

    @Resource
    private EntityAct entityAct;

    @Resource
    private UserContext userContext;

    @Resource
    private TaskDao taskDao;

    @Override
    public Wrapper<TaskLogEntity> getListCondition(Map<String, Object> params) {
        LambdaHashMap<String, Object> lambdaHashMap = new LambdaHashMap<>(params);
        LambdaQueryWrapper<TaskLogEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.orderByDesc(TaskLogEntity::getId);

        List<Long> ownedTaskIds = taskDao.selectList(new LambdaQueryWrapper<TaskEntity>()
                        .eq(TaskEntity::getUserId, userContext.requireUserId())
                        .select(TaskEntity::getId))
                .stream().map(TaskEntity::getId).collect(Collectors.toList());
        if (ownedTaskIds.isEmpty()) {
            wrapper.eq(TaskLogEntity::getId, -1L);
        } else {
            wrapper.in(TaskLogEntity::getTaskId, ownedTaskIds);
        }

        Object id = lambdaHashMap.get(TaskLogEntity::getId);
        wrapper.eq(!StringUtils.isEmpty(id), TaskLogEntity::getId, id);
        Object taskId = lambdaHashMap.get(TaskLogEntity::getTaskId);
        wrapper.eq(!StringUtils.isEmpty(taskId), TaskLogEntity::getTaskId, taskId);
        return wrapper;
    }

    @Override
    public List<TaskLogListTo> formatList(List<TaskLogEntity> list) {
        return list.stream().map(item -> {
            TaskLogListTo to = new TaskLogListTo();
            EntityUtils.copySameFields(item, to);
            String annexFile = item.getAnnexFile();
            if (!StringUtils.isEmpty(annexFile)) to.setAnnexFileList(JSONArray.parseArray(annexFile, AnnexFile.class));
            return to;
        }).collect(Collectors.toList());
    }

    @Override
    public void add(TaskLogSaveVo taskLogSaveVo) {
        R.dataParamsAssert(taskLogSaveVo == null, "请求参数不能为空");
        Long userId = userContext.requireUserId();
        requireOwnedTask(taskLogSaveVo.getTaskId(), userId);
        TaskLogEntity entity = new TaskLogEntity();
        entity.setTaskId(taskLogSaveVo.getTaskId());
        entity.setLogContent(taskLogSaveVo.getLogContent());
        List<AnnexFile> annexFileList = taskLogSaveVo.getAnnexFileList();
        entity.setAnnexFile(annexFileList == null ? "[]" : JSONObject.toJSONString(annexFileList));
        R.dataParamsAssert(!taskLogService.save(entity), "日志保存失败，请稍后重试");
    }

    @Override
    public TaskLogInfoTo formatOne(TaskLogEntity entity) {
        TaskLogInfoTo to = new TaskLogInfoTo();
        EntityUtils.copySameFields(entity, to);
        String annexFile = entity.getAnnexFile();
        if (!StringUtils.isEmpty(annexFile)) to.setAnnexFileList(JSONArray.parseArray(annexFile, AnnexFile.class));
        return to;
    }

    @Override
    public void update(TaskLogUpdateVo updateVo) {
        R.dataParamsAssert(updateVo == null || updateVo.getId() == null, "日志ID不能为空");
        Long userId = userContext.requireUserId();
        TaskLogEntity entity = getOwnedLog(updateVo.getId(), userId);
        if (updateVo.getTaskId() != null && !updateVo.getTaskId().equals(entity.getTaskId())) {
            requireOwnedTask(updateVo.getTaskId(), userId);
            entity.setTaskId(updateVo.getTaskId());
        }
        if (updateVo.getLogContent() != null) entity.setLogContent(updateVo.getLogContent());
        if (updateVo.getAnnexFileList() != null) entity.setAnnexFile(JSONObject.toJSONString(updateVo.getAnnexFileList()));
        entity.setUpdateTime(DateUtils.currentDateTime());
        R.dataParamsAssert(!taskLogService.updateById(entity), "日志更新失败，请稍后重试");
    }

    @Override
    public void delete(String[] ids) {
        Long userId = userContext.requireUserId();
        List<Long> idList = parseIds(ids);
        List<TaskLogEntity> logs = taskLogService.listByIds(idList);
        R.dataParamsAssert(logs.size() != idList.size(), "日志不存在或无权操作");
        Set<Long> taskIds = logs.stream().map(TaskLogEntity::getTaskId).collect(Collectors.toSet());
        Set<Long> ownedTaskIds = taskDao.selectList(new LambdaQueryWrapper<TaskEntity>()
                        .eq(TaskEntity::getUserId, userId).in(TaskEntity::getId, taskIds))
                .stream().map(TaskEntity::getId).collect(Collectors.toSet());
        R.dataParamsAssert(!ownedTaskIds.containsAll(taskIds), "日志不存在或无权操作");
        taskLogService.update(new LambdaUpdateWrapper<TaskLogEntity>()
                .set(TaskLogEntity::getDeleteTime, DateUtils.currentDateTime())
                .in(TaskLogEntity::getId, idList));
    }

    @Override
    public TaskLogInfoTo getOne(Long id) {
        return formatOne(getOwnedLog(id, userContext.requireUserId()));
    }

    private TaskEntity requireOwnedTask(Long taskId, Long userId) {
        R.dataParamsAssert(taskId == null || taskId <= 0L, "任务ID不正确");
        TaskEntity task = taskDao.selectOne(new LambdaQueryWrapper<TaskEntity>()
                .eq(TaskEntity::getId, taskId)
                .eq(TaskEntity::getUserId, userId));
        R.dataParamsAssert(task == null, "任务不存在或无权操作");
        return task;
    }

    private TaskLogEntity getOwnedLog(Long id, Long userId) {
        R.dataParamsAssert(id == null || id <= 0L, "日志ID不正确");
        TaskLogEntity entity = taskLogService.getById(id);
        R.dataParamsAssert(entity == null, "日志不存在或无权操作");
        requireOwnedTask(entity.getTaskId(), userId);
        return entity;
    }

    private List<Long> parseIds(String[] ids) {
        R.dataParamsAssert(ids == null || ids.length == 0, "请选择要操作的日志");
        Set<Long> idSet = new LinkedHashSet<>();
        for (String value : ids) {
            String text = value == null ? "" : value.trim();
            R.dataParamsAssert(!text.matches("^\\d{1,18}$"), "日志ID格式不正确");
            idSet.add(Long.parseLong(text));
        }
        return new ArrayList<>(idSet);
    }
}
