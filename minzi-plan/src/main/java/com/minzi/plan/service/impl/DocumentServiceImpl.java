package com.minzi.plan.service.impl;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.minzi.common.core.map.LambdaHashMap;
import com.minzi.common.core.query.R;
import com.minzi.common.core.tools.EntityAct;
import com.minzi.common.core.tools.UserContext;
import com.minzi.common.core.tools.lock.DistributedLock;
import com.minzi.common.core.tools.resubmit.Resubmit;
import com.minzi.common.utils.DateUtils;
import com.minzi.common.utils.EntityUtils;
import com.minzi.common.utils.StringUtils;
import com.minzi.plan.dao.DocumentDao;
import com.minzi.plan.model.entity.DocumentEntity;
import com.minzi.plan.model.enums.DocumentEnums;
import com.minzi.plan.model.to.document.DocumentInfoTo;
import com.minzi.plan.model.to.document.DocumentListTo;
import com.minzi.plan.model.vo.document.DocumentSaveVo;
import com.minzi.plan.model.vo.document.DocumentUpdateVo;
import com.minzi.plan.service.DocumentService;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.annotation.Resource;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class DocumentServiceImpl extends ServiceImpl<DocumentDao, DocumentEntity> implements DocumentService {

    private static final int MAX_NAME_LENGTH = 100;
    private static final int MAX_KEYWORD_LENGTH = 100;
    private static final int MAX_DOCUMENT_LENGTH = 2_000_000;

    @Resource
    private DocumentService documentService;

    @Resource
    private EntityAct entityAct;

    @Resource
    private UserContext userContext;

    @Resource
    private RedisTemplate<String, String> redisTemplate;

    /**
     * 所有筛选条件均通过 MyBatis-Plus 的参数占位符绑定，不拼接用户输入的 SQL。
     * 数字参数先做白名单格式校验，避免把非法值交给数据库做隐式类型转换。
     */
    @Override
    public Wrapper<DocumentEntity> getListCondition(Map<String, Object> params) {
        LambdaHashMap<String, Object> lambdaHashMap = new LambdaHashMap<>(params);
        LambdaQueryWrapper<DocumentEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.orderByDesc(DocumentEntity::getId);
        wrapper.orderByAsc(DocumentEntity::getFileType);
        wrapper.eq(DocumentEntity::getUserId, requireUserId());

        Long pid = parseOptionalLong(lambdaHashMap.get(DocumentEntity::getPid), "目录");
        if (pid != null) wrapper.eq(DocumentEntity::getPid, pid);

        String keyword = normalizeKeyword(lambdaHashMap.get(DocumentEntity::getName));
        if (keyword != null) wrapper.like(DocumentEntity::getName, keyword);

        Integer fileType = parseOptionalFileType(lambdaHashMap.get(DocumentEntity::getFileType));
        if (fileType != null) wrapper.eq(DocumentEntity::getFileType, fileType);

        return wrapper;
    }

    @Override
    public List<DocumentListTo> formatList(List<DocumentEntity> list) {
        return list.stream()
                .map(item -> {
                    DocumentListTo to = new DocumentListTo();
                    EntityUtils.copySameFields(item, to);
                    // 列表接口只返回目录元信息，文档正文统一由详情接口按需加载。
                    to.setContent(null);
                    return to;
                })
                .sorted(Comparator.comparingInt(to -> to.getFileType() == 2 ? 0 : 1))
                .collect(Collectors.toList());
    }

    @DistributedLock(prefixKey = "file:", key = "#ids")
    @Resubmit(voClass = DocumentSaveVo.class)
    @Override
    public void add(DocumentSaveVo fileSaveVo) {
        Long userId = requireUserId();
        R.dataParamsAssert(fileSaveVo == null, "请求参数不能为空");
        String name = validateName(fileSaveVo.getName());
        Integer fileType = fileSaveVo.getFileType();
        R.dataParamsAssert(fileType == null, "文件类型不能为空");
        R.dataParamsAssert(fileType != DocumentEnums.MenuType.WEN_DANG.getCode()
                && fileType != DocumentEnums.MenuType.WEN_JIAN_JIA.getCode(), "文件类型不正确");

        Long pid = fileSaveVo.getPid() == null ? 0L : fileSaveVo.getPid();
        validateParentFolder(pid, userId);
        ensureNameAvailable(userId, pid, name, null);

        DocumentEntity entity = new DocumentEntity();
        entity.setPid(pid);
        entity.setUserId(userId);
        entity.setName(name);
        entity.setFileType(fileType);
        entity.setCreateTime(DateUtils.currentDateTime());
        R.dataParamsAssert(!documentService.save(entity), "创建失败，请稍后重试");
    }

    @Override
    public DocumentInfoTo formatOne(DocumentEntity entity) {
        DocumentInfoTo to = new DocumentInfoTo();
        EntityUtils.copySameFields(entity, to);
        return to;
    }

    /**
     * 覆盖通用详情查询，只允许读取当前用户自己的文件。
     */
    @Override
    public DocumentInfoTo getOne(Long id) {
        R.dataParamsAssert(id == null || id <= 0, "文档ID不能为空");
        DocumentEntity entity = requireOwnedFile(id, requireUserId());
        return formatOne(entity);
    }

    /**
     * 只允许修改名称和父目录，userId、fileType、content 等字段不接受客户端直接覆盖。
     */
    @Override
    public void update(DocumentUpdateVo updateVo) {
        Long userId = requireUserId();
        R.dataParamsAssert(updateVo == null || updateVo.getId() == null, "文件ID不能为空");
        DocumentEntity entity = requireOwnedFile(updateVo.getId(), userId);

        String name = updateVo.getName() == null ? entity.getName() : validateName(updateVo.getName());
        Long targetPid = updateVo.getPid() == null ? entity.getPid() : updateVo.getPid();
        R.dataParamsAssert(targetPid != null && targetPid < 0, "目标目录不正确");
        validateParentFolder(targetPid, userId);
        R.dataParamsAssert(targetPid.equals(entity.getId()), "不能将文件移动到自身目录");
        if (Integer.valueOf(DocumentEnums.MenuType.WEN_JIAN_JIA.getCode()).equals(entity.getFileType())) {
            R.dataParamsAssert(isDescendant(userId, entity.getId(), targetPid), "不能将文件夹移动到自己的子文件夹中");
        }
        ensureNameAvailable(userId, targetPid, name, entity.getId());

        boolean updated = documentService.update(new LambdaUpdateWrapper<DocumentEntity>()
                .eq(DocumentEntity::getId, entity.getId())
                .eq(DocumentEntity::getUserId, userId)
                .set(DocumentEntity::getName, name)
                .set(DocumentEntity::getPid, targetPid));
        R.dataParamsAssert(!updated, "保存失败，请稍后重试");
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public void delete(String[] ids) {
        Long userId = requireUserId();
        R.dataParamsAssert(ids == null || ids.length == 0, "请选择要删除的文件");

        List<DocumentEntity> userFileList = documentService.list(
                new LambdaQueryWrapper<DocumentEntity>().eq(DocumentEntity::getUserId, userId)
        );
        Map<Long, DocumentEntity> ownedFileMap = new HashMap<>();
        Map<Long, List<DocumentEntity>> pidListMap = new HashMap<>();
        for (DocumentEntity file : userFileList) {
            ownedFileMap.put(file.getId(), file);
            pidListMap.computeIfAbsent(file.getPid(), key -> new ArrayList<>()).add(file);
        }

        Set<Long> deleteIdSet = new HashSet<>();
        for (String idText : ids) {
            Long id = parseRequiredLong(idText, "文件ID");
            R.dataParamsAssert(!ownedFileMap.containsKey(id), "文件不存在或无权访问");
            collectAllChildIds(id, pidListMap, deleteIdSet);
        }
        R.dataParamsAssert(deleteIdSet.isEmpty(), "请选择要删除的文件");
        documentService.remove(new LambdaQueryWrapper<DocumentEntity>()
                .eq(DocumentEntity::getUserId, userId)
                .in(DocumentEntity::getId, deleteIdSet));
    }

    /**
     * 使用 visited 集合防止历史脏数据形成的目录环导致无限递归。
     */
    private void collectAllChildIds(Long parentId, Map<Long, List<DocumentEntity>> pidMap, Set<Long> result) {
        if (!result.add(parentId)) return;
        List<DocumentEntity> children = pidMap.get(parentId);
        if (children == null) return;
        for (DocumentEntity child : children) {
            collectAllChildIds(child.getId(), pidMap, result);
        }
    }

    @Override
    public void saveDocument(DocumentUpdateVo vo) {
        Long userId = requireUserId();
        R.dataParamsAssert(vo == null || vo.getId() == null, "文档ID不能为空");
        DocumentEntity entity = requireOwnedFile(vo.getId(), userId);
        R.dataParamsAssert(!Integer.valueOf(DocumentEnums.MenuType.WEN_DANG.getCode()).equals(entity.getFileType()), "当前不是可编辑的文档");

        String content = vo.getContent() == null ? "" : vo.getContent();
        R.dataParamsAssert(content.length() > MAX_DOCUMENT_LENGTH, "文档内容过大，无法保存");
        boolean updated = documentService.update(new LambdaUpdateWrapper<DocumentEntity>()
                .eq(DocumentEntity::getId, entity.getId())
                .eq(DocumentEntity::getUserId, userId)
                .eq(DocumentEntity::getFileType, DocumentEnums.MenuType.WEN_DANG.getCode())
                .set(DocumentEntity::getContent, content));
        R.dataParamsAssert(!updated, "文档保存失败，请稍后重试");
    }

    @Override
    public List<DocumentListTo> folderList(Map<String, Object> params) {
        Long userId = requireUserId();
        Long movingId = parseRequiredLong(params.get("id"), "文件ID");
        Long pid = parseRequiredLong(params.get("pid"), "目录ID");
        requireOwnedFile(movingId, userId);

        Set<Long> excludedIds = new HashSet<>();
        excludedIds.add(movingId);
        DocumentEntity movingFile = requireOwnedFile(movingId, userId);
        if (Integer.valueOf(DocumentEnums.MenuType.WEN_JIAN_JIA.getCode()).equals(movingFile.getFileType())) {
            collectDescendantIds(userId, movingFile.getId(), excludedIds);
        }

        List<DocumentEntity> fileEntityList = documentService.list(new LambdaQueryWrapper<DocumentEntity>()
                .eq(DocumentEntity::getUserId, userId)
                .eq(DocumentEntity::getPid, pid)
                .eq(DocumentEntity::getFileType, DocumentEnums.MenuType.WEN_JIAN_JIA.getCode())
                .notIn(DocumentEntity::getId, excludedIds));
        return fileEntityList.stream().map(item -> {
            DocumentListTo to = new DocumentListTo();
            EntityUtils.copySameFields(item, to);
            return to;
        }).collect(Collectors.toList());
    }

    private Long requireUserId() {
        Long userId = userContext.getUserId();
        R.dataParamsAssert(userId == null || userId <= 0L, "登录状态已失效，请重新登录");
        return userId;
    }

    private DocumentEntity requireOwnedFile(Long id, Long userId) {
        DocumentEntity entity = id == null ? null : documentService.getOne(new LambdaQueryWrapper<DocumentEntity>()
                .eq(DocumentEntity::getId, id)
                .eq(DocumentEntity::getUserId, userId));
        R.dataParamsAssert(entity == null, "文件不存在或无权访问");
        return entity;
    }

    private void validateParentFolder(Long pid, Long userId) {
        if (pid == null || pid == 0L) return;
        DocumentEntity parent = requireOwnedFile(pid, userId);
        R.dataParamsAssert(!Integer.valueOf(DocumentEnums.MenuType.WEN_JIAN_JIA.getCode()).equals(parent.getFileType()), "目标目录不存在");
        R.dataParamsAssert(parent.getId().equals(parent.getPid()), "目标目录层级异常");
    }

    private boolean isDescendant(Long userId, Long ancestorId, Long candidateId) {
        Set<Long> visited = new HashSet<>();
        Long currentId = candidateId;
        while (currentId != null && currentId != 0L && visited.add(currentId)) {
            if (currentId.equals(ancestorId)) return true;
            DocumentEntity current = documentService.getOne(new LambdaQueryWrapper<DocumentEntity>()
                    .eq(DocumentEntity::getId, currentId)
                    .eq(DocumentEntity::getUserId, userId));
            if (current == null) return false;
            currentId = current.getPid();
        }
        return false;
    }

    private void collectDescendantIds(Long userId, Long ancestorId, Set<Long> result) {
        List<DocumentEntity> userFolders = documentService.list(new LambdaQueryWrapper<DocumentEntity>()
                .eq(DocumentEntity::getUserId, userId)
                .eq(DocumentEntity::getFileType, DocumentEnums.MenuType.WEN_JIAN_JIA.getCode()));
        Map<Long, List<DocumentEntity>> childrenMap = new HashMap<>();
        for (DocumentEntity file : userFolders) {
            childrenMap.computeIfAbsent(file.getPid(), key -> new ArrayList<>()).add(file);
        }
        Deque<Long> queue = new ArrayDeque<>();
        queue.add(ancestorId);
        Set<Long> visited = new HashSet<>();
        while (!queue.isEmpty()) {
            Long parentId = queue.poll();
            if (!visited.add(parentId)) continue;
            List<DocumentEntity> children = childrenMap.get(parentId);
            if (children == null) continue;
            for (DocumentEntity child : children) {
                result.add(child.getId());
                queue.add(child.getId());
            }
        }
    }

    private void ensureNameAvailable(Long userId, Long pid, String name, Long excludeId) {
        LambdaQueryWrapper<DocumentEntity> wrapper = new LambdaQueryWrapper<DocumentEntity>()
                .eq(DocumentEntity::getUserId, userId)
                .eq(DocumentEntity::getPid, pid)
                .eq(DocumentEntity::getName, name);
        if (excludeId != null) wrapper.ne(DocumentEntity::getId, excludeId);
        R.dataParamsAssert(documentService.count(wrapper) > 0, "当前目录下已存在同名文件或文件夹");
    }

    private String validateName(String value) {
        String name = value == null ? "" : value.trim();
        R.dataParamsAssert(StringUtils.isEmpty(name), "名称不能为空");
        R.dataParamsAssert(name.length() > MAX_NAME_LENGTH, "名称不能超过 " + MAX_NAME_LENGTH + " 个字符");
        R.dataParamsAssert(containsControlCharacter(name), "名称包含非法字符");
        return name;
    }

    private String normalizeKeyword(Object value) {
        if (value == null) return null;
        String keyword = String.valueOf(value).trim();
        if (keyword.isEmpty()) return null;
        R.dataParamsAssert(keyword.length() > MAX_KEYWORD_LENGTH, "搜索关键字不能超过 " + MAX_KEYWORD_LENGTH + " 个字符");
        R.dataParamsAssert(containsControlCharacter(keyword), "搜索关键字包含非法字符");
        return keyword;
    }

    private boolean containsControlCharacter(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (Character.isISOControl(value.charAt(i))) return true;
        }
        return false;
    }

    private Long parseOptionalLong(Object value, String label) {
        if (value == null) return null;
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : parseRequiredLong(text, label);
    }

    private Long parseRequiredLong(Object value, String label) {
        String text = value == null ? "" : String.valueOf(value).trim();
        R.dataParamsAssert(StringUtils.isEmpty(text), label + "不能为空");
        R.dataParamsAssert(!text.matches("^\\d{1,18}$"), label + "参数格式不正确");
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            R.dataParamsAssert(true, label + "参数格式不正确");
            return null;
        }
    }

    private Integer parseOptionalFileType(Object value) {
        if (value == null) return null;
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) return null;
        R.dataParamsAssert(!"1".equals(text) && !"2".equals(text), "文件类型参数不正确");
        return Integer.valueOf(text);
    }
}
