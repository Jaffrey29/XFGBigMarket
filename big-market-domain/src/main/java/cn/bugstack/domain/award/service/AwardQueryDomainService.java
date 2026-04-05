package cn.bugstack.domain.award.service;

import cn.bugstack.domain.award.model.entity.AwardEntity;
import cn.bugstack.domain.award.repository.IAwardRepository;

import java.util.List;

/**
 * 领域服务示例：只依赖 {@link IAwardRepository}，不依赖 MyBatis / DAO。
 * 纯 Java，默认不加 Spring 注解，避免 domain 模块依赖 Spring。
 */
public class AwardQueryDomainService {

    private final IAwardRepository awardRepository;

    public AwardQueryDomainService(IAwardRepository awardRepository) {
        this.awardRepository = awardRepository;
    }

    public List<AwardEntity> listTopAwardsForMarketing() {
        return awardRepository.queryTopAwards();
    }

}
