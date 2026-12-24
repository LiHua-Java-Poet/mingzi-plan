package com.minzi.plan.controller;
import com.minzi.common.core.query.PageUtils;
import com.minzi.common.core.query.R;
import com.minzi.common.core.tools.cache.CacheClean;
import com.minzi.plan.model.to.task.TaskInfoTo;
import com.minzi.plan.model.to.task.TaskListTo;
import com.minzi.plan.model.vo.task.TaskSaveVo;
import com.minzi.plan.model.vo.task.TaskUpdateVo;
import com.minzi.plan.service.TaskService;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import jakarta.annotation.Resource;
import java.util.List;
import java.util.Map;
@RestController
@RequestMapping("/app/task")
@Tag(name = "任务管理")
public class TaskController {
    @Resource
    private TaskService taskService;
    @Operation(summary = "获取到用户的任务列表")
    @GetMapping("/list")
    public R list(@RequestParam Map<String,Object> params) {
        if (StringUtils.isEmpty(params.get("page"))){
            List<TaskListTo> all = taskService.all(params);
            return R.ok().setData(all);
        }
        PageUtils pageUtils = taskService.queryPage(params);
        return R.ok().setData(pageUtils);
    }
    @Operation(summary = "获取到任务信息", description = "获取到计划的信息")
    @GetMapping("/info")
    public R info(@RequestParam Long id) {
        TaskInfoTo one = taskService.getOne(id);
        return R.ok().setData(one);
    }
    @Operation(summary = "获取到任务信息", description = "获取到分享任务信息接口")
    @GetMapping("/shareTaskInfo")
    public R shareTaskInfo(@RequestParam String code) {
        TaskInfoTo one = taskService.shareTaskInfo(code);
        return R.ok().setData(one);
    }
    @Operation(summary = "获取到对应的分享Code", description = "获取到对应的分享Code")
    @GetMapping("/getShareCode")
    public R getShareCode(@RequestParam Long id) {
        String code = taskService.getShareCode(id);
        return R.ok().setData(code);
    }
    @Operation(summary = "分享修改任务")
    @CacheClean(business = "plan", userId = false)
    @PostMapping("/shareUpdate")
    public R shareUpdate(@RequestBody TaskUpdateVo vo) {
        taskService.shareUpdate(vo);
        return R.ok();
    }
    @Operation(summary = "保存新增任务")
    @CacheClean(business = "plan")
    @PostMapping("/save")
    public R save(@RequestBody TaskSaveVo vo) {
        taskService.add(vo);
        return R.ok();
    }
    @Operation(summary = "保存新增任务")
    @CacheClean(business = "plan")
    @PostMapping("/update")
    public R update(@RequestBody TaskUpdateVo vo) {
        taskService.update(vo);
        return R.ok();
    }
    @Operation(summary = "删除任务")
    @CacheClean(business = "plan")
    @PostMapping("/delete")
    public R delete(@RequestBody String[] ids) {
        taskService.delete(ids);
        return R.ok();
    }
    @Operation(summary = "完成任务")
    @CacheClean(business = "plan")
    @PostMapping("/completeTask")
    public R completeTask(@RequestBody String[] ids) {
        taskService.completeTask(ids);
        return R.ok();
    }
    @Operation(summary = "取消任务")
    @CacheClean(business = "plan")
    @PostMapping("/cancelTask")
    public R cancelTask(@RequestBody String[] ids) {
        taskService.cancelTask(ids);
        return R.ok();
    }
    @Operation(summary = "获取到唯一码")
    @GetMapping("/getUniqueCode")
    public R getUniqueCode() {
        String one = taskService.getUniqueCode();
        return R.ok().setData(one);
    }
    @Operation(summary = "更新任务的备注内容")
    @CacheClean(business = "plan")
    @PostMapping("/updateRemark")
    public R updateRemark(@RequestBody TaskUpdateVo updateVo) {
        taskService.updateRemark(updateVo);
        return R.ok();
    }
}
