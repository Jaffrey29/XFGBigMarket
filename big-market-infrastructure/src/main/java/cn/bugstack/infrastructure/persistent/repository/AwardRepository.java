package cn.bugstack.infrastructure.persistent.repository;

import cn.bugstack.domain.award.model.entity.AwardEntity;
import cn.bugstack.domain.award.repository.IAwardRepository;
import cn.bugstack.infrastructure.persistent.dao.IAwardDao;
import cn.bugstack.infrastructure.persistent.po.Award;
import org.springframework.stereotype.Repository;

import javax.annotation.Resource;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 奖品仓储实现：战术层 —— 对接 MyBatis DAO，并把 PO 转为领域实体。
 */
@Repository
public class AwardRepository implements IAwardRepository {

    @Resource
    private IAwardDao awardDao;

    @Override
    public List<AwardEntity> queryTopAwards() {
        List<Award> list = awardDao.queryAwardList();
        return list.stream().map(this::toEntity).collect(Collectors.toList());
    }

    private AwardEntity toEntity(Award po) {
        if (po == null) {
            return null;
        }
        return AwardEntity.builder()
                .awardId(po.getAwardId())
                .awardKey(po.getAwardKey())
                .awardConfig(po.getAwardConfig())
                .awardDesc(po.getAwardDesc())
                .build();
    }

}
