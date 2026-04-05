package cn.bugstack.test.domain;

import cn.bugstack.domain.award.model.entity.AwardEntity;
import cn.bugstack.domain.award.repository.IAwardRepository;
import cn.bugstack.domain.award.service.AwardQueryDomainService;
import com.alibaba.fastjson.JSON;
import lombok.extern.slf4j.Slf4j;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.junit4.SpringRunner;

import javax.annotation.Resource;
import java.util.List;

/**
 * 难度作业：通过领域仓储接口访问数据，并由领域服务编排（不直接注入 DAO）。
 */
@Slf4j
@RunWith(SpringRunner.class)
@SpringBootTest
public class AwardRepositoryDomainTest {

    @Resource
    private IAwardRepository awardRepository;

    @Test
    public void test_awardRepository_queryTopAwards() {
        List<AwardEntity> list = awardRepository.queryTopAwards();
        Assert.assertNotNull(list);
        Assert.assertFalse(list.isEmpty());
        log.info("仓储(领域端口)测试结果：{}", JSON.toJSONString(list));
    }

    @Test
    public void test_domainService_via_repository() {
        AwardQueryDomainService domainService = new AwardQueryDomainService(awardRepository);
        List<AwardEntity> list = domainService.listTopAwardsForMarketing();
        Assert.assertNotNull(list);
        Assert.assertFalse(list.isEmpty());
        log.info("领域服务测试结果：{}", JSON.toJSONString(list));
    }

}
