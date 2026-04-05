package cn.bugstack.domain.award.model.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 奖品领域实体（与持久化 PO 分离，便于领域演进与防腐）。
 * 难度作业：仓储接口返回领域形状，不由 Infrastructure 的 {@code Award} PO 直接泄漏进领域规则。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AwardEntity {

    private Integer awardId;
    private String awardKey;
    private String awardConfig;
    private String awardDesc;

}
