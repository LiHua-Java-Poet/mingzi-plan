package com.minzi.plan.service.impl;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.minzi.common.core.map.LambdaHashMap;
import com.minzi.common.core.query.R;
import com.minzi.common.core.tools.EntityAct;
import com.minzi.common.core.tools.UserContext;
import com.minzi.common.core.tools.resubmit.Resubmit;
import com.minzi.common.utils.EntityUtils;
import com.minzi.common.utils.StringUtils;
import com.minzi.plan.dao.MessageDao;
import com.minzi.plan.dao.SessionDao;
import com.minzi.plan.model.entity.MessageEntity;
import com.minzi.plan.model.entity.SessionEntity;
import com.minzi.plan.model.to.session.SessionInfoTo;
import com.minzi.plan.model.to.session.SessionListTo;
import com.minzi.plan.model.vo.session.SessionSaveVo;
import com.minzi.plan.model.vo.session.SessionUpdateVo;
import com.minzi.plan.service.SessionService;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class SessionServiceImpl extends ServiceImpl<SessionDao, SessionEntity> implements SessionService {

    @Resource
    private SessionService sessionService;

    @Resource
    private UserContext userContext;

    @Resource
    private EntityAct entityAct;

    @Resource
    private RedisTemplate<String, String> redisTemplate;

    @Resource
    private MessageDao messageDao;

    @Override
    public Wrapper<SessionEntity> getListCondition(Map<String, Object> params) {
        LambdaHashMap<String, Object> lambdaHashMap = new LambdaHashMap<>(params);
        LambdaQueryWrapper<SessionEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.orderByDesc(SessionEntity::getUpdateTime);
        wrapper.orderByDesc(SessionEntity::getId);
        wrapper.eq(SessionEntity::getUserId, userContext.requireUserId());
        return wrapper;
    }

    @Override
    public List<SessionListTo> formatList(List<SessionEntity> list) {
        return list.stream().map(item -> {
            SessionListTo to = new SessionListTo();
            EntityUtils.copySameFields(item, to);
            return to;
        }).collect(Collectors.toList());
    }

    @Resubmit(voClass = SessionSaveVo.class)
    @Override
    public void add(SessionSaveVo sessionSaveVo) {
        R.dataParamsAssert(sessionSaveVo == null, "请求参数不能为空");
        Long userId = userContext.requireUserId();
        SessionEntity entity = new SessionEntity();
        entity.setTitle(validateTitle(sessionSaveVo.getTitle()));
        entity.setUserId(userId);
        R.dataParamsAssert(!sessionService.save(entity), "会话创建失败，请稍后重试");
    }

    @Override
    public SessionInfoTo formatOne(SessionEntity entity) {
        SessionInfoTo to = new SessionInfoTo();
        EntityUtils.copySameFields(entity, to);
        return to;
    }

    @Override
    public SessionInfoTo getOne(Long id) {
        return formatOne(requireOwnedSession(id, userContext.requireUserId()));
    }

    @Override
    public void update(SessionUpdateVo updateVo) {
        R.dataParamsAssert(updateVo == null || updateVo.getId() == null, "会话ID不能为空");
        SessionEntity entity = requireOwnedSession(updateVo.getId(), userContext.requireUserId());
        if (updateVo.getTitle() != null) entity.setTitle(validateTitle(updateVo.getTitle()));
        R.dataParamsAssert(!sessionService.updateById(entity), "会话更新失败，请稍后重试");
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public void delete(String[] ids) {
        Long userId = userContext.requireUserId();
        List<Long> idList = parseIds(ids);
        long ownedCount = sessionService.count(new LambdaQueryWrapper<SessionEntity>()
                .eq(SessionEntity::getUserId, userId).in(SessionEntity::getId, idList));
        R.dataParamsAssert(ownedCount != idList.size(), "会话不存在或无权操作");
        messageDao.delete(new LambdaQueryWrapper<MessageEntity>()
                .eq(MessageEntity::getUserId, userId).in(MessageEntity::getSessionId, idList));
        sessionService.remove(new LambdaQueryWrapper<SessionEntity>()
                .eq(SessionEntity::getUserId, userId).in(SessionEntity::getId, idList));
    }

    private SessionEntity requireOwnedSession(Long id, Long userId) {
        R.dataParamsAssert(id == null || id <= 0L, "会话ID不正确");
        SessionEntity entity = sessionService.getOne(new LambdaQueryWrapper<SessionEntity>()
                .eq(SessionEntity::getId, id).eq(SessionEntity::getUserId, userId));
        R.dataParamsAssert(entity == null, "会话不存在或无权操作");
        return entity;
    }

    private String validateTitle(String value) {
        String title = value == null ? "" : value.trim();
        R.dataParamsAssert(StringUtils.isEmpty(title), "会话标题不能为空");
        R.dataParamsAssert(title.length() > 100, "会话标题不能超过 100 个字符");
        return title;
    }

    private List<Long> parseIds(String[] ids) {
        R.dataParamsAssert(ids == null || ids.length == 0, "请选择要删除的会话");
        Set<Long> idSet = new LinkedHashSet<>();
        for (String value : ids) {
            String text = value == null ? "" : value.trim();
            R.dataParamsAssert(!text.matches("^\\d{1,18}$"), "会话ID格式不正确");
            idSet.add(Long.parseLong(text));
        }
        return new ArrayList<>(idSet);
    }
}
