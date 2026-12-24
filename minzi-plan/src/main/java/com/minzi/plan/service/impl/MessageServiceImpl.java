package com.minzi.plan.service.impl;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.minzi.common.core.map.LambdaHashMap;
import com.minzi.common.core.query.R;
import com.minzi.common.core.tools.EntityAct;
import com.minzi.common.core.tools.UserContext;
import com.minzi.common.utils.DateUtils;
import com.minzi.common.utils.EntityUtils;
import com.minzi.common.utils.ObjectUtils;
import com.minzi.plan.dao.MessageDao;
import com.minzi.plan.model.entity.MessageEntity;
import com.minzi.plan.model.entity.SessionEntity;
import com.minzi.plan.model.to.message.MessageInfoTo;
import com.minzi.plan.model.to.message.MessageListTo;
import com.minzi.plan.model.vo.message.MessageSaveVo;
import com.minzi.plan.model.vo.message.MessageUpdateVo;
import com.minzi.plan.service.MessageService;
import com.minzi.plan.service.SessionService;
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
public class MessageServiceImpl extends ServiceImpl<MessageDao, MessageEntity> implements MessageService {

    @Resource
    private MessageService messageService;

    @Resource
    private EntityAct entityAct;

    @Resource
    private UserContext userContext;

    @Resource
    private SessionService sessionService;

    @Override
    public Wrapper<MessageEntity> getListCondition(Map<String, Object> params) {
        LambdaHashMap<String, Object> lambdaHashMap = new LambdaHashMap<>(params);
        LambdaQueryWrapper<MessageEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.orderByDesc(MessageEntity::getId);
        wrapper.eq(MessageEntity::getUserId, userContext.requireUserId());
        Object sessionId = lambdaHashMap.get(MessageEntity::getSessionId);
        wrapper.eq(!StringUtils.isEmpty(sessionId), MessageEntity::getSessionId, sessionId);
        return wrapper;
    }

    @Override
    public List<MessageListTo> formatList(List<MessageEntity> list) {
        entityAct.oneToOne(list, MessageEntity::getSessionEntity);
        return list.stream().map(item -> {
            MessageListTo to = new MessageListTo();
            EntityUtils.copySameFields(item, to);
            to.setSessionTitle(item.getSessionEntity() == null ? "" : ObjectUtils.getFieldValue(item.getSessionEntity(), SessionEntity::getTitle));
            return to;
        }).collect(Collectors.toList());
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public void add(MessageSaveVo messageSaveVo) {
        R.dataParamsAssert(messageSaveVo == null, "请求参数不能为空");
        Long userId = userContext.requireUserId();
        requireOwnedSession(messageSaveVo.getSessionId(), userId);
        MessageEntity entity = new MessageEntity();
        entity.setSessionId(messageSaveVo.getSessionId());
        entity.setCollectType(messageSaveVo.getCollectType());
        entity.setContent(messageSaveVo.getContent());
        entity.setMessageType(messageSaveVo.getMessageType());
        entity.setUserId(userId);
        R.dataParamsAssert(!messageService.save(entity), "收藏保存失败，请稍后重试");

        sessionService.update(new LambdaUpdateWrapper<SessionEntity>()
                .eq(SessionEntity::getId, entity.getSessionId())
                .eq(SessionEntity::getUserId, userId)
                .set(SessionEntity::getUpdateTime, DateUtils.currentDateTime()));
    }

    @Override
    public MessageInfoTo formatOne(MessageEntity entity) {
        MessageInfoTo to = new MessageInfoTo();
        EntityUtils.copySameFields(entity, to);
        return to;
    }

    @Override
    public MessageInfoTo getOne(Long id) {
        return formatOne(requireOwnedMessage(id, userContext.requireUserId()));
    }

    @Override
    public void update(MessageUpdateVo updateVo) {
        R.dataParamsAssert(updateVo == null || updateVo.getId() == null, "收藏ID不能为空");
        Long userId = userContext.requireUserId();
        MessageEntity entity = requireOwnedMessage(updateVo.getId(), userId);
        if (updateVo.getSessionId() != null && !updateVo.getSessionId().equals(entity.getSessionId())) {
            requireOwnedSession(updateVo.getSessionId(), userId);
            entity.setSessionId(updateVo.getSessionId());
        }
        if (updateVo.getCollectType() != null) entity.setCollectType(updateVo.getCollectType());
        if (updateVo.getContent() != null) entity.setContent(updateVo.getContent());
        if (updateVo.getMessageType() != null) entity.setMessageType(updateVo.getMessageType());
        R.dataParamsAssert(!messageService.updateById(entity), "收藏更新失败，请稍后重试");
    }

    @Override
    public void delete(String[] ids) {
        Long userId = userContext.requireUserId();
        List<Long> idList = parseIds(ids);
        long ownedCount = messageService.count(new LambdaQueryWrapper<MessageEntity>()
                .eq(MessageEntity::getUserId, userId).in(MessageEntity::getId, idList));
        R.dataParamsAssert(ownedCount != idList.size(), "收藏不存在或无权操作");
        messageService.remove(new LambdaQueryWrapper<MessageEntity>()
                .eq(MessageEntity::getUserId, userId).in(MessageEntity::getId, idList));
    }

    private void requireOwnedSession(Long sessionId, Long userId) {
        R.dataParamsAssert(sessionId == null || sessionId <= 0L, "会话ID不正确");
        SessionEntity session = sessionService.getOne(new LambdaQueryWrapper<SessionEntity>()
                .eq(SessionEntity::getId, sessionId).eq(SessionEntity::getUserId, userId));
        R.dataParamsAssert(session == null, "会话不存在或无权操作");
    }

    private MessageEntity requireOwnedMessage(Long id, Long userId) {
        R.dataParamsAssert(id == null || id <= 0L, "收藏ID不正确");
        MessageEntity entity = messageService.getOne(new LambdaQueryWrapper<MessageEntity>()
                .eq(MessageEntity::getId, id).eq(MessageEntity::getUserId, userId));
        R.dataParamsAssert(entity == null, "收藏不存在或无权操作");
        return entity;
    }

    private List<Long> parseIds(String[] ids) {
        R.dataParamsAssert(ids == null || ids.length == 0, "请选择要删除的收藏");
        Set<Long> idSet = new LinkedHashSet<>();
        for (String value : ids) {
            String text = value == null ? "" : value.trim();
            R.dataParamsAssert(!text.matches("^\\d{1,18}$"), "收藏ID格式不正确");
            idSet.add(Long.parseLong(text));
        }
        return new ArrayList<>(idSet);
    }
}
