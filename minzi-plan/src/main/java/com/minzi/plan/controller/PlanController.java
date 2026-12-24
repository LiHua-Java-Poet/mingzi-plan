package com.minzi.plan.controller;
import com.minzi.common.core.query.PageUtils;
import com.minzi.common.core.query.R;
import com.minzi.common.core.tools.cache.CacheClean;
import com.minzi.common.core.tools.cache.Cacheable;
import com.minzi.plan.model.to.plan.PlanInfoTo;
import com.minzi.plan.model.to.plan.PlanListTo;
import com.minzi.plan.model.vo.plan.PlanSaveVo;
import com.minzi.plan.model.vo.plan.PlanUpdateVo;
import com.minzi.plan.service.PlanService;
import com.minzi.plan.service.TaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import jakarta.annotation.Resource;
import java.util.List;
import java.util.Map;
@RestController
@RequestMapping("/app/plan")
@Tag(name = "计划管理")
public class PlanController {
    @Resource
    private PlanService planService;
    @Resource
    private TaskService taskService;
    @Cacheable(business = "plan")
    @Operation(summary = "获取到用户的计划列表")
    @GetMapping("/list")
    public R list(@RequestParam Map<String, Object> params) {
        if (StringUtils.isEmpty(params.get("page"))) {
            List<PlanListTo> all = planService.all(params);
            return R.ok().setData(all);
        }
        PageUtils pageUtils = planService.queryPage(params);
        return R.ok().setData(pageUtils);
    }
    @Cacheable(business = "plan")
    @Operation(summary = "获取到计划的信息", description = "获取到计划的信息")
    @GetMapping("/info")
    public R info(@RequestParam Long id) {
        PlanInfoTo one = planService.getOne(id);
        return R.ok().setData(one);
    }
    @Operation(summary = "保存新增计划", description = "获取到计划的信息")
    @CacheClean(business = "plan")
    @PostMapping("/save")
    public R save(@RequestBody PlanSaveVo vo) {
        planService.add(vo);
        return R.ok();
    }
    @Operation(summary = "更新计划", description = "更新计划")
    @CacheClean(business = "plan")
    @PostMapping("/update")
    public R update(@RequestBody PlanUpdateVo vo) {
        planService.update(vo);
        return R.ok();
    }
    @Operation(summary = "删除计划")
    @CacheClean(business = "plan")
    @PostMapping("/delete")
    public R delete(@RequestBody String[] ids) {
        planService.delete(ids);
        return R.ok();
    }
    @Operation(summary = "取消计划", description = "更新计划")
    @CacheClean(business = "plan")
    @PostMapping("/cancelPlan")
    public R cancelPlan(@RequestBody String[] ids) {
        planService.cancelPlan(ids);
        return R.ok();
    }
    @Operation(summary = "下发多个任务", description = "下发多个任务")
    @PostMapping("/deliver")
    @CacheClean(business = "plan")
    public R deliver(@RequestBody String[] ids) {
        Long id = Long.parseLong(ids[0]);
        planService.deliver(id);
        return R.ok().setData(null);
    }
    @Operation(summary = "获取到唯一码")
    @GetMapping("/getUniqueCode")
    public R getUniqueCode() {
        String one = taskService.getUniqueCode();
        return R.ok().setData(one);
    }
}
