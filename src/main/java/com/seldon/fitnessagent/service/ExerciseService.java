package com.seldon.fitnessagent.service;

import com.seldon.fitnessagent.mapper.ExerciseMapper;
import com.seldon.fitnessagent.model.Exercise;
import com.seldon.fitnessagent.model.enums.Difficulty;
import com.seldon.fitnessagent.model.enums.Equipment;
import com.seldon.fitnessagent.model.enums.ExerciseCategory;
import com.seldon.fitnessagent.model.enums.MuscleGroup;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/**
 * 动作库查询服务（前端动作库页面 + 计划生成向导筛选项数据源）。
 *
 * <p>查询复用 {@link ExerciseMapper#selectCandidates}（GLOBAL ACTIVE + 本人 USER ACTIVE），
 * keyword 在内存里对名称/英文名/别名做模糊过滤（当前库规模小，够用）。
 *
 * @author lyx-anning
 */
@Service
public class ExerciseService {

    /** 字典项：枚举码 + 中文标签 */
    public record DictOption(String code, String label) {
    }

    /** 禁忌标签字典（表里存逗号分隔码，无 Java 枚举，集中在此维护） */
    private static final List<DictOption> CONTRAINDICATIONS = List.of(
            new DictOption("KNEE", "膝盖"),
            new DictOption("LOWER_BACK", "下背"),
            new DictOption("SHOULDER", "肩部"),
            new DictOption("WRIST", "手腕"),
            new DictOption("HYPERTENSION", "高血压"));

    private final ExerciseMapper exerciseMapper;

    public ExerciseService(ExerciseMapper exerciseMapper) {
        this.exerciseMapper = exerciseMapper;
    }

    /** 四组字典 + 禁忌标签，供筛选/表单下拉，前端不硬编码枚举 */
    public Map<String, List<DictOption>> dicts() {
        Map<String, List<DictOption>> map = new LinkedHashMap<>();
        map.put("muscle", Arrays.stream(MuscleGroup.values())
                .map(e -> new DictOption(e.name(), e.getLabel())).toList());
        map.put("category", Arrays.stream(ExerciseCategory.values())
                .map(e -> new DictOption(e.name(), e.getLabel())).toList());
        map.put("equipment", Arrays.stream(Equipment.values())
                .map(e -> new DictOption(e.name(), e.getLabel())).toList());
        map.put("difficulty", Arrays.stream(Difficulty.values())
                .map(e -> new DictOption(e.name(), e.getLabel())).toList());
        map.put("contraindication", CONTRAINDICATIONS);
        return map;
    }

    /**
     * 动作列表：category 单值；muscle/equipment/difficulty 支持逗号分隔多值（非法码静默丢弃）；
     * keyword 匹配 名称/英文名/别名。
     */
    public List<Exercise> list(Long userId, String category, String muscle,
                               String equipment, String difficulty, String keyword) {
        List<Exercise> rows = exerciseMapper.selectCandidates(userId,
                validCode(category, c -> ExerciseCategory.from(c) != null),
                validCodes(equipment, c -> Equipment.from(c) != null),
                validCodes(difficulty, c -> Difficulty.from(c) != null),
                validCodes(muscle, c -> MuscleGroup.from(c) != null));
        if (keyword == null || keyword.isBlank()) {
            return rows;
        }
        String kw = keyword.trim().toLowerCase(Locale.ROOT);
        return rows.stream().filter(e -> matches(e, kw)).toList();
    }

    private boolean matches(Exercise e, String kw) {
        return contains(e.getName(), kw) || contains(e.getNameEn(), kw) || contains(e.getAliases(), kw);
    }

    private boolean contains(String field, String kw) {
        return field != null && field.toLowerCase(Locale.ROOT).contains(kw);
    }

    private String validCode(String raw, Predicate<String> validator) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String code = raw.trim().toUpperCase(Locale.ROOT);
        return validator.test(code) ? code : null;
    }

    private List<String> validCodes(String raw, Predicate<String> validator) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        List<String> codes = Arrays.stream(raw.split(","))
                .map(s -> s.trim().toUpperCase(Locale.ROOT))
                .filter(s -> !s.isEmpty() && validator.test(s))
                .distinct()
                .toList();
        return codes.isEmpty() ? null : codes;
    }
}
