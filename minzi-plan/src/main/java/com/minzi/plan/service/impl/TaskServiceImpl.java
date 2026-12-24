package com.minzi.plan.service.impl;

import com.alibaba.fastjson.JSON;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.minzi.common.core.map.LambdaHashMap;
import com.minzi.common.core.model.AnnexFile;
import com.minzi.common.core.model.entity.UserEntity;
import com.minzi.common.core.model.enums.AnnexFileEnum;
import com.minzi.common.core.query.R;
import com.minzi.common.core.tools.EntityAct;
import com.minzi.common.core.tools.UserContext;
import com.minzi.common.core.tools.resubmit.Resubmit;
import com.minzi.common.core.tools.utils.AnnexFileUtils;
import com.minzi.common.utils.EntityUtils;
import com.minzi.common.utils.SnowflakeIdGenerator;
import com.minzi.plan.dao.TaskDao;
import com.minzi.plan.model.entity.PlanEntity;
import com.minzi.plan.model.entity.TaskEntity;
import com.minzi.plan.model.entity.TaskLogEntity;
import com.minzi.plan.model.to.plan.PlanInfoTo;
import com.minzi.plan.model.to.task.TaskInfoTo;
import com.minzi.plan.model.to.task.TaskItemTo;
import com.minzi.plan.model.to.task.TaskListTo;
import com.minzi.plan.model.to.taskLog.TaskLogListTo;
import com.minzi.plan.model.vo.task.TaskSaveVo;
import com.minzi.plan.model.vo.task.TaskUpdateVo;
import com.minzi.plan.service.PlanService;
import com.minzi.plan.service.TaskLogService;
import com.minzi.plan.service.TaskService;
import lombok.extern.java.Log;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import jakarta.annotation.Resource;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Log
@Service
public class TaskServiceImpl extends ServiceImpl<TaskDao, TaskEntity> implements TaskService {

    private static final String ID_PATTERN = "^\\d{1,18}$";

    @Resource
    private TaskService taskService;

    @Resource
    private UserContext userContext;

    @Resource
    private PlanService planService;

    @Resource
    private TaskLogService taskLogService;

    @Resource
    private EntityAct entityAct;

    @Resource
    private RedisTemplate<String, String> redisTemplate;

    @Override
    public TaskInfoTo formatOne(TaskEntity entity) {
        TaskInfoTo to = new TaskInfoTo();
        EntityUtils.copySameFields(entity, to);

        entityAct.oneToOne(entity, TaskEntity::getPlanEntity);
        entityAct.oneToMany(entity, TaskEntity::getTaskLogEntityList);
        Optional.ofNullable(entity.getPlanEntity()).ifPresent(value -> {
            PlanInfoTo planInfoTo = new PlanInfoTo();
            EntityUtils.copySameFields(value, planInfoTo);
            to.setPlanInfoTo(planInfoTo);
        });
        Optional.ofNullable(entity.getTaskLogEntityList()).ifPresent(value -> {
            List<TaskLogListTo> taskLogListTos = taskLogService.formatList(value);
            to.setTaskLogListTo(taskLogListTos);
        });
        to.setItemToList(parseItems(entity.getRemark()));
        to.setAnnexFiles(parseAnnexFiles(entity.getAnnexFile()));
        return to;
    }

    @Override
    public Wrapper<TaskEntity> getListCondition(Map<String, Object> params) {
        LambdaHashMap<String, Object> lambdaHashMap = new LambdaHashMap<>(params);
        LambdaQueryWrapper<TaskEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.orderByDesc(TaskEntity::getId);
        Object key = params.get("key");
        Optional.ofNullable(key).ifPresent(obj -> wrapper.and(w -> w
                .like(TaskEntity::getTaskName, key)
                .or().like(TaskEntity::getDescription, key)
                .or().like(TaskEntity::getRemark, key)));

        wrapper.eq(TaskEntity::getUserId, userContext.requireUserId());

        Object id = lambdaHashMap.get(TaskEntity::getId);
        wrapper.eq(!StringUtils.isEmpty(id), TaskEntity::getId, id);
        Object status = lambdaHashMap.get(TaskEntity::getStatus);
        wrapper.eq(!StringUtils.isEmpty(status), TaskEntity::getStatus, status);
        Object taskType = params.get("taskType");
        wrapper.eq(!StringUtils.isEmpty(taskType), TaskEntity::getTaskType, taskType);
        Object startTime = params.get("startTime");
        Object endTime = params.get("endTime");
        wrapper.ge(!StringUtils.isEmpty(startTime), TaskEntity::getTaskTime, startTime);
        wrapper.le(!StringUtils.isEmpty(endTime), TaskEntity::getTaskTime, endTime);
        return wrapper;
    }

    @Override
    public List<TaskListTo> formatList(List<TaskEntity> list) {
        entityAct.oneToOne(list, TaskEntity::getPlanEntity);
        return list.stream().map(item -> {
            TaskListTo to = new TaskListTo();
            EntityUtils.copySameFields(item, to);
            to.setItemToList(parseItems(item.getRemark()));
            return to;
        }).collect(Collectors.toList());
    }

    @Resubmit(voClass = TaskSaveVo.class)
    @Transactional(rollbackFor = Exception.class)
    @Override
    public void add(TaskSaveVo taskSaveVo) {
        R.dataParamsAssert(taskSaveVo == null, "请求参数不能为空");
        Long userId = userContext.requireUserId();
        TaskEntity save = new TaskEntity();
        EntityUtils.copySameFields(taskSaveVo, save);
        save.setUserId(userId);
        save.setStatus(1);

        List<TaskItemTo> itemToList = taskSaveVo.getItemToList() == null ? new ArrayList<>() : taskSaveVo.getItemToList();
        itemToList.forEach(item -> item.setLabel("unStart"));
        save.setRemark(JSON.toJSONString(itemToList));

        PlanEntity plan = null;
        if (save.getPlanId() != null && save.getPlanId() != 0L) {
            plan = planService.getOne(new LambdaQueryWrapper<PlanEntity>()
                    .eq(PlanEntity::getId, save.getPlanId())
                    .eq(PlanEntity::getUserId, userId));
            R.dataParamsAssert(plan == null || !Integer.valueOf(1).equals(plan.getStatus()), "关联的计划不存在或不是进行中状态");
        } else {
            save.setPlanId(0L);
        }

        AnnexFileUtils.fillAnnexFiles(taskSaveVo, save);
        R.dataParamsAssert(!taskService.save(save), "任务创建失败，请稍后重试");

        if (plan != null) {
            plan.setTaskTotal((plan.getTaskTotal() == null ? 0 : plan.getTaskTotal()) + 1);
            R.dataParamsAssert(!planService.updateById(plan), "计划任务数量更新失败，请稍后重试");
        }
    }

    @Resubmit(voClass = TaskUpdateVo.class)
    @Override
    public void update(TaskUpdateVo taskUpdateVo) {
        Long userId = userContext.requireUserId();
        R.dataParamsAssert(taskUpdateVo == null || taskUpdateVo.getId() == null, "任务ID不能为空");
        TaskEntity entity = requireOwnedTask(taskUpdateVo.getId(), userId);
        applyEditableFields(entity, taskUpdateVo);
        R.dataParamsAssert(!taskService.updateById(entity), "任务保存失败，请稍后重试");
    }

    @Resubmit(voClass = TaskUpdateVo.class)
    @Override
    public void shareUpdate(TaskUpdateVo updateVo) {
        R.dataParamsAssert(updateVo == null || updateVo.getId() == null, "任务ID不能为空");
        String shareCode = updateVo.getShareCode() == null ? "" : updateVo.getShareCode().trim();
        R.dataParamsAssert(StringUtils.isEmpty(shareCode), "分享码不能为空");
        String taskId = redisTemplate.opsForValue().get(shareCode);
        R.dataParamsAssert(taskId == null || !String.valueOf(updateVo.getId()).equals(taskId.trim()), "分享链接无效或已过期");
        TaskEntity entity = taskService.getById(updateVo.getId());
        R.dataParamsAssert(entity == null, "分享的任务不存在或已删除");
        applyEditableFields(entity, updateVo);
        R.dataParamsAssert(!taskService.updateById(entity), "任务保存失败，请稍后重试");
    }

    /**
     * 任务编辑只接受内容字段，禁止客户端通过通用更新接口篡改所属用户、计划、状态或时间字段。
     */
    private void applyEditableFields(TaskEntity entity, TaskUpdateVo updateVo) {
        if (updateVo.getTaskName() != null) entity.setTaskName(updateVo.getTaskName());
        if (updateVo.getDescription() != null) entity.setDescription(updateVo.getDescription());
        if (updateVo.getTaskTime() != null) entity.setTaskTime(updateVo.getTaskTime());
        if (updateVo.getUseTime() != null) entity.setUseTime(updateVo.getUseTime());
        if (updateVo.getLockTime() != null) entity.setLockTime(updateVo.getLockTime());
        if (updateVo.getTaskType() != null) entity.setTaskType(updateVo.getTaskType());
        if (updateVo.getItemToList() != null) entity.setRemark(JSON.toJSONString(updateVo.getItemToList()));
        if (updateVo.getAnnexFiles() != null) {
            Map<String, Integer> suffixMap = AnnexFileEnum.FileType.toMap(AnnexFileEnum.FileType::getName, AnnexFileEnum.FileType::getCode);
            updateVo.getAnnexFiles().forEach(item -> item.setFileType(suffixMap.get(item.getFileSuffix())));
            entity.setAnnexFile(JSON.toJSONString(updateVo.getAnnexFiles()));
        }
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public void completeTask(String[] ids) {
        Long userId = userContext.requireUserId();
        List<Long> idList = parseIds(ids);
        Map<Long, Integer> completedByPlan = new HashMap<>();
        for (Long id : idList) {
            TaskEntity task = taskService.getOne(new LambdaQueryWrapper<TaskEntity>()
                    .eq(TaskEntity::getId, id)
                    .eq(TaskEntity::getUserId, userId)
                    .eq(TaskEntity::getStatus, 1));
            if (task == null) continue;
            // 只有从未完成状态成功改到已完成时才累计计划进度，重复请求不会重复加分。
            boolean changed = taskService.update(new LambdaUpdateWrapper<TaskEntity>()
                    .eq(TaskEntity::getId, id)
                    .eq(TaskEntity::getUserId, userId)
                    .eq(TaskEntity::getStatus, 1)
                    .set(TaskEntity::getStatus, 2));
            if (changed && task.getPlanId() != null && task.getPlanId() != 0L) {
                completedByPlan.merge(task.getPlanId(), 1, Integer::sum);
            }
        }
        if (completedByPlan.isEmpty()) return;
        List<PlanEntity> plans = planService.list(new LambdaQueryWrapper<PlanEntity>()
                .eq(PlanEntity::getUserId, userId)
                .in(PlanEntity::getId, completedByPlan.keySet()));
        for (PlanEntity plan : plans) {
            int total = plan.getTaskTotal() == null ? 0 : plan.getTaskTotal();
            int progress = (plan.getTaskProgress() == null ? 0 : plan.getTaskProgress()) + completedByPlan.getOrDefault(plan.getId(), 0);
            plan.setTaskProgress(Math.min(total, progress));
            if (!Integer.valueOf(3).equals(plan.getStatus())) {
                plan.setStatus(total > 0 && progress >= total ? 2 : 1);
            }
        }
        if (!plans.isEmpty()) {
            R.dataParamsAssert(!planService.updateBatchById(plans), "计划进度更新失败，请稍后重试");
        }
    }

    @Override
    public void cancelTask(String[] ids) {
        Long userId = userContext.requireUserId();
        for (Long id : parseIds(ids)) {
            taskService.update(new LambdaUpdateWrapper<TaskEntity>()
                    .eq(TaskEntity::getId, id)
                    .eq(TaskEntity::getUserId, userId)
                    .eq(TaskEntity::getStatus, 1)
                    .set(TaskEntity::getStatus, 3));
        }
    }

    @Override
    public String getUniqueCode() {
        ValueOperations<String, String> valueOperations = redisTemplate.opsForValue();
        String uniqueCode = SnowflakeIdGenerator.nextId() + "";
        valueOperations.set(uniqueCode, uniqueCode, 30);
        return uniqueCode;
    }

    @Override
    public void updateRemark(TaskUpdateVo updateVo) {
        Long userId = userContext.requireUserId();
        R.dataParamsAssert(updateVo == null || updateVo.getId() == null, "任务ID不能为空");
        R.dataParamsAssert(updateVo.getItemToList() == null, "任务项不能为空");
        TaskEntity task = requireOwnedTask(updateVo.getId(), userId);
        task.setRemark(JSON.toJSONString(updateVo.getItemToList()));
        R.dataParamsAssert(!taskService.updateById(task), "任务项保存失败，请稍后重试");
    }

    @Override
    public String getShareCode(Long id) {
        Long userId = userContext.requireUserId();
        requireOwnedTask(id, userId);
        ValueOperations<String, String> valueOperations = redisTemplate.opsForValue();
        String oldShareCode = valueOperations.get("taskShare_" + id);
        if (!StringUtils.isEmpty(oldShareCode)) return oldShareCode;
        String shareCode = generateRandomCode(24);
        long expireTime = 24;
        TimeUnit unit = TimeUnit.HOURS;
        valueOperations.set(shareCode, id + "", expireTime, unit);
        valueOperations.set("taskShare_" + id, shareCode, expireTime, unit);
        return shareCode;
    }

    private String generateRandomCode(int length) {
        String chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
        SecureRandom random = new SecureRandom();
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) sb.append(chars.charAt(random.nextInt(chars.length())));
        return sb.toString();
    }

    @Override
    public TaskInfoTo shareTaskInfo(String code) {
        String shareCode = code == null ? "" : code.trim();
        R.dataParamsAssert(StringUtils.isEmpty(shareCode), "分享码不能为空");
        String taskId = redisTemplate.opsForValue().get(shareCode);
        R.dataParamsAssert(taskId == null || !taskId.matches(ID_PATTERN), "分享链接无效或已过期");
        TaskEntity entity = taskService.getById(Long.parseLong(taskId));
        R.dataParamsAssert(entity == null, "分享的任务不存在或已删除");
        return taskService.formatOne(entity);
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public void delete(String[] ids) {
        Long userId = userContext.requireUserId();
        List<Long> idList = parseIds(ids);
        List<TaskEntity> tasks = taskService.list(new LambdaQueryWrapper<TaskEntity>()
                .eq(TaskEntity::getUserId, userId)
                .in(TaskEntity::getId, idList));
        R.dataParamsAssert(tasks.size() != idList.size(), "任务不存在或无权操作");
        if (tasks.isEmpty()) return;

        Map<Long, Integer> totalDelta = new HashMap<>();
        Map<Long, Integer> progressDelta = new HashMap<>();
        for (TaskEntity task : tasks) {
            if (task.getPlanId() != null && task.getPlanId() != 0L) {
                totalDelta.merge(task.getPlanId(), 1, Integer::sum);
                if (Integer.valueOf(2).equals(task.getStatus())) {
                    progressDelta.merge(task.getPlanId(), 1, Integer::sum);
                }
            }
        }
        taskLogService.remove(new LambdaQueryWrapper<TaskLogEntity>().in(TaskLogEntity::getTaskId, idList));
        boolean removed = taskService.remove(new LambdaQueryWrapper<TaskEntity>()
                .eq(TaskEntity::getUserId, userId)
                .in(TaskEntity::getId, idList));
        R.dataParamsAssert(!removed, "任务删除失败，请稍后重试");

        if (!totalDelta.isEmpty()) {
            List<PlanEntity> plans = planService.list(new LambdaQueryWrapper<PlanEntity>()
                    .eq(PlanEntity::getUserId, userId)
                    .in(PlanEntity::getId, totalDelta.keySet()));
            for (PlanEntity plan : plans) {
                int total = Math.max(0, (plan.getTaskTotal() == null ? 0 : plan.getTaskTotal()) - totalDelta.get(plan.getId()));
                int progress = Math.max(0, (plan.getTaskProgress() == null ? 0 : plan.getTaskProgress())
                        - progressDelta.getOrDefault(plan.getId(), 0));
                progress = Math.min(total, progress);
                plan.setTaskTotal(total);
                plan.setTaskProgress(progress);
                if (!Integer.valueOf(3).equals(plan.getStatus())) {
                    plan.setStatus(total > 0 && progress >= total ? 2 : 1);
                }
            }
            if (!plans.isEmpty()) planService.updateBatchById(plans);
        }
    }

    @Override
    public TaskInfoTo getOne(Long id) {
        Long userId = userContext.requireUserId();
        return taskService.formatOne(requireOwnedTask(id, userId));
    }

    private TaskEntity requireOwnedTask(Long id, Long userId) {
        R.dataParamsAssert(id == null || id <= 0L, "任务ID不正确");
        TaskEntity entity = taskService.getOne(new LambdaQueryWrapper<TaskEntity>()
                .eq(TaskEntity::getId, id)
                .eq(TaskEntity::getUserId, userId));
        R.dataParamsAssert(entity == null, "任务不存在或无权操作");
        return entity;
    }

    private List<Long> parseIds(String[] ids) {
        R.dataParamsAssert(ids == null || ids.length == 0, "请选择操作的任务");
        Set<Long> idSet = new LinkedHashSet<>();
        for (String value : ids) {
            String text = value == null ? "" : value.trim();
            R.dataParamsAssert(!text.matches(ID_PATTERN), "任务ID格式不正确");
            idSet.add(Long.parseLong(text));
        }
        return new ArrayList<>(idSet);
    }

    private List<TaskItemTo> parseItems(String remark) {
        if (StringUtils.isEmpty(remark)) return new ArrayList<>();
        List<TaskItemTo> items = JSON.parseArray(remark, TaskItemTo.class);
        return items == null ? new ArrayList<>() : items;
    }

    private List<AnnexFile> parseAnnexFiles(String annexFile) {
        if (StringUtils.isEmpty(annexFile)) return new ArrayList<>();
        List<AnnexFile> files = JSON.parseArray(annexFile, AnnexFile.class);
        return files == null ? new ArrayList<>() : files;
    }
}
