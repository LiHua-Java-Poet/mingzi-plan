package com.minzi.plan.service.impl;

import com.alibaba.fastjson.JSON;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.minzi.common.core.map.LambdaHashMap;
import com.minzi.common.core.model.AnnexFile;
import com.minzi.common.core.query.R;
import com.minzi.common.core.tools.EntityAct;
import com.minzi.common.core.tools.UserContext;
import com.minzi.common.core.tools.lock.DistributedLock;
import com.minzi.common.core.tools.utils.AnnexFileUtils;
import com.minzi.common.utils.DateUtils;
import com.minzi.common.utils.EntityUtils;
import com.minzi.plan.dao.PlanDao;
import com.minzi.plan.model.entity.PlanEntity;
import com.minzi.plan.model.entity.TaskEntity;
import com.minzi.plan.model.entity.TaskLogEntity;
import com.minzi.plan.model.to.plan.PlanInfoTo;
import com.minzi.plan.model.to.plan.PlanItemTo;
import com.minzi.plan.model.to.plan.PlanListTo;
import com.minzi.plan.model.vo.plan.PlanSaveVo;
import com.minzi.plan.model.vo.plan.PlanUpdateVo;
import com.minzi.plan.service.PlanService;
import com.minzi.plan.service.TaskLogService;
import com.minzi.plan.service.TaskService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class PlanServiceImpl extends ServiceImpl<PlanDao, PlanEntity> implements PlanService {

    private static final String ID_PATTERN = "^\\d{1,18}$";

    @Resource
    private PlanService planService;

    @Resource
    private UserContext userContext;

    @Resource
    private EntityAct entityAct;

    @Resource
    private TaskService taskService;

    @Resource
    private TaskLogService taskLogService;

    @Override
    public Wrapper<PlanEntity> getListCondition(Map<String, Object> params) {
        LambdaHashMap<String, Object> lambdaHashMap = new LambdaHashMap<>(params);
        LambdaQueryWrapper<PlanEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.orderByDesc(PlanEntity::getId);
        Long userId = userContext.requireUserId();
        wrapper.eq(PlanEntity::getUserId, userId);

        Object id = lambdaHashMap.get(PlanEntity::getId);
        wrapper.eq(!StringUtils.isEmpty(id), PlanEntity::getId, id);
        Object status = lambdaHashMap.get(PlanEntity::getStatus);
        wrapper.eq(!StringUtils.isEmpty(status), PlanEntity::getStatus, status);
        return wrapper;
    }

    @Override
    public List<PlanListTo> formatList(List<PlanEntity> list) {
        return list.stream().map(item -> {
            PlanListTo to = new PlanListTo();
            EntityUtils.copySameFields(item, to);
            return to;
        }).collect(Collectors.toList());
    }

    @Override
    public void add(PlanSaveVo planSaveVo) {
        R.dataParamsAssert(planSaveVo == null, "请求参数不能为空");
        Long userId = userContext.requireUserId();
        PlanEntity entity = new PlanEntity();
        EntityUtils.copySameFields(planSaveVo, entity);
        entity.setUserId(userId);
        entity.setCycleType(1);
        entity.setStartTime(DateUtils.currentDateTime());
        entity.setStatus(1);
        entity.setPlanType(planSaveVo.getPlanType());
        entity.setTaskProgress(0);
        R.dataParamsAssert(entity.getTaskTotal() != null && entity.getTaskTotal() < 0, "任务数量不能小于 0");
        if (entity.getTaskTotal() == null) entity.setTaskTotal(0);
        entity.setPlanInfo(JSON.toJSONString(planSaveVo.getItemToList() == null ? new ArrayList<>() : planSaveVo.getItemToList()));
        AnnexFileUtils.fillAnnexFiles(planSaveVo, entity);
        R.dataParamsAssert(!planService.save(entity), "计划创建失败，请稍后重试");
    }

    @Override
    public PlanInfoTo formatOne(PlanEntity entity) {
        PlanInfoTo to = new PlanInfoTo();
        entityAct.oneToMany(entity, PlanEntity::getTaskEntityList);
        EntityUtils.copySameFields(entity, to);
        List<TaskEntity> taskEntityList = entity.getTaskEntityList() == null ? new ArrayList<>() : entity.getTaskEntityList();
        to.setTowardProgress((int) taskEntityList.stream().filter(b -> Integer.valueOf(1).equals(b.getStatus())).count());
        to.setTaskEntityList(taskEntityList);
        to.setAnnexFiles(parseAnnexFiles(entity.getAnnexFile()));
        to.setPlanInfo(parsePlanItems(entity.getPlanInfo()));
        return to;
    }

    @DistributedLock(prefixKey = "plan:", key = "#planUpdateVo.id")
    @Override
    public void update(PlanUpdateVo planUpdateVo) {
        R.dataParamsAssert(planUpdateVo == null || planUpdateVo.getId() == null, "计划ID不能为空");
        Long userId = userContext.requireUserId();
        PlanEntity entity = requireOwnedPlan(planUpdateVo.getId(), userId);
        R.dataParamsAssert(planUpdateVo.getTaskTotal() != null && planUpdateVo.getTaskTotal() < 0, "任务数量不能小于 0");
        EntityUtils.copySameFields(planUpdateVo, entity);
        if (planUpdateVo.getItemToList() != null) entity.setPlanInfo(JSON.toJSONString(planUpdateVo.getItemToList()));
        if (planUpdateVo.getAnnexFiles() != null) entity.setAnnexFile(JSON.toJSONString(planUpdateVo.getAnnexFiles()));
        R.dataParamsAssert(!planService.updateById(entity), "计划保存失败，请稍后重试");
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public void delete(String[] ids) {
        Long userId = userContext.requireUserId();
        List<Long> idList = parseIds(ids);
        List<PlanEntity> plans = planService.list(new LambdaQueryWrapper<PlanEntity>()
                .eq(PlanEntity::getUserId, userId)
                .in(PlanEntity::getId, idList));
        R.dataParamsAssert(plans.size() != idList.size(), "计划不存在或无权操作");
        if (plans.isEmpty()) return;

        List<TaskEntity> tasks = taskService.list(new LambdaQueryWrapper<TaskEntity>()
                .eq(TaskEntity::getUserId, userId)
                .in(TaskEntity::getPlanId, idList));
        if (!tasks.isEmpty()) {
            List<Long> taskIds = tasks.stream().map(TaskEntity::getId).collect(Collectors.toList());
            taskLogService.remove(new LambdaQueryWrapper<TaskLogEntity>().in(TaskLogEntity::getTaskId, taskIds));
            taskService.removeByIds(taskIds);
        }
        boolean removed = planService.remove(new LambdaQueryWrapper<PlanEntity>()
                .eq(PlanEntity::getUserId, userId)
                .in(PlanEntity::getId, idList));
        R.dataParamsAssert(!removed, "计划删除失败，请稍后重试");
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public void deliver(Long id) {
        Long userId = userContext.requireUserId();
        PlanEntity plan = requireOwnedPlan(id, userId);
        R.dataParamsAssert(!Integer.valueOf(1).equals(plan.getStatus()), "只有进行中的计划可以下发任务");
        entityAct.oneToMany(plan, PlanEntity::getTaskEntityList);
        List<TaskEntity> taskEntityList = plan.getTaskEntityList() == null ? new ArrayList<>() : plan.getTaskEntityList();

        TaskEntity task = new TaskEntity();
        task.setStatus(1);
        String rule = StringUtils.isEmpty(plan.getTaskRule()) ? plan.getPlanName() : plan.getTaskRule();
        task.setTaskName(rule + " 第" + (taskEntityList.size() + 1) + "次");
        task.setTaskTime(DateUtils.currentDateTime());
        task.setUserId(userId);
        task.setPlanId(plan.getId());
        task.setRemark(StringUtils.isEmpty(plan.getPlanInfo()) ? "[]" : plan.getPlanInfo());
        R.dataParamsAssert(!taskService.save(task), "任务下发失败，请稍后重试");

        // 下发任务与直接新建关联任务都必须维护计划的任务总数。
        plan.setTaskTotal((plan.getTaskTotal() == null ? 0 : plan.getTaskTotal()) + 1);
        R.dataParamsAssert(!planService.updateById(plan), "计划任务数量更新失败，请稍后重试");
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public void cancelPlan(String[] ids) {
        Long userId = userContext.requireUserId();
        List<Long> idList = parseIds(ids);
        List<PlanEntity> plans = planService.list(new LambdaQueryWrapper<PlanEntity>()
                .eq(PlanEntity::getUserId, userId)
                .in(PlanEntity::getId, idList));
        R.dataParamsAssert(plans.size() != idList.size(), "计划不存在或无权操作");
        for (PlanEntity plan : plans) {
            R.dataParamsAssert(!Integer.valueOf(1).equals(plan.getStatus()), "只有进行中的计划可以取消");
        }
        R.dataParamsAssert(plans.isEmpty(), "请选择要取消的计划");
        for (PlanEntity plan : plans) plan.setStatus(3);
        planService.updateBatchById(plans);

        List<TaskEntity> activeTasks = taskService.list(new LambdaQueryWrapper<TaskEntity>()
                .eq(TaskEntity::getUserId, userId)
                .in(TaskEntity::getPlanId, idList)
                .eq(TaskEntity::getStatus, 1));
        activeTasks.forEach(task -> task.setStatus(3));
        if (!activeTasks.isEmpty()) taskService.updateBatchById(activeTasks);
    }

    @Override
    public PlanInfoTo getOne(Long id) {
        Long userId = userContext.requireUserId();
        return planService.formatOne(requireOwnedPlan(id, userId));
    }

    private PlanEntity requireOwnedPlan(Long id, Long userId) {
        R.dataParamsAssert(id == null || id <= 0L, "计划ID不正确");
        PlanEntity plan = planService.getOne(new LambdaQueryWrapper<PlanEntity>()
                .eq(PlanEntity::getId, id)
                .eq(PlanEntity::getUserId, userId));
        R.dataParamsAssert(plan == null, "计划不存在或无权操作");
        return plan;
    }

    private List<Long> parseIds(String[] ids) {
        R.dataParamsAssert(ids == null || ids.length == 0, "请选择要操作的计划");
        Set<Long> idSet = new LinkedHashSet<>();
        for (String value : ids) {
            String text = value == null ? "" : value.trim();
            R.dataParamsAssert(!text.matches(ID_PATTERN), "计划ID格式不正确");
            idSet.add(Long.parseLong(text));
        }
        return new ArrayList<>(idSet);
    }

    private List<PlanItemTo> parsePlanItems(String value) {
        if (StringUtils.isEmpty(value)) return new ArrayList<>();
        List<PlanItemTo> items = JSON.parseArray(value, PlanItemTo.class);
        return items == null ? new ArrayList<>() : items;
    }

    private List<AnnexFile> parseAnnexFiles(String value) {
        if (StringUtils.isEmpty(value)) return new ArrayList<>();
        List<AnnexFile> files = JSON.parseArray(value, AnnexFile.class);
        return files == null ? new ArrayList<>() : files;
    }
}
