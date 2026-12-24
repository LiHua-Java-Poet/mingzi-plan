package com.minzi.common.core.tools;


import com.minzi.common.core.model.entity.UserEntity;
import com.minzi.common.core.query.R;
import org.springframework.stereotype.Component;


@Component
public class UserContext {

    public static ThreadLocal<UserEntity> threadUserLocal = new ThreadLocal<>();

    public UserEntity getUserInfo() {
        return threadUserLocal.get();
    }

    public Long getUserId() {
        UserEntity userEntity = threadUserLocal.get();
        return userEntity == null ? 0L : userEntity.getId();
    }

    /**
     * 获取已登录用户 ID，未登录时直接阻止业务继续查询或写入。
     */
    public Long requireUserId() {
        Long userId = getUserId();
        R.dataParamsAssert(userId == null || userId <= 0L, "请先登录后再操作");
        return userId;
    }

    public void setUserInfo(String name, String userName, long userId, Integer type) {
        UserEntity userEntity = new UserEntity();
        userEntity.setId(userId);
        userEntity.setName(name);
        userEntity.setUserName(userName);
        userEntity.setType(type);
        threadUserLocal.set(userEntity);
    }

}
