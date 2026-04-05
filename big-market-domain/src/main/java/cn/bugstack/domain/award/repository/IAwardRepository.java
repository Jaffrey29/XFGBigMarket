package cn.bugstack.domain.award.repository;

import cn.bugstack.domain.award.model.entity.AwardEntity;

import java.util.List;

/**
 * 奖品仓储（领域端口）。由 Infrastructure 实现，内部可调用 MyBatis DAO。
 */
public interface IAwardRepository {

    /**
     * 查询奖品列表（与当前 DAO 能力对齐：教案 limit 10）。
     */
    List<AwardEntity> queryTopAwards();

}
