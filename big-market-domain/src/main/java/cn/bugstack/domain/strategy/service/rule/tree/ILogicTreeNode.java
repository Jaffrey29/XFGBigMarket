package cn.bugstack.domain.strategy.service.rule.tree;

import cn.bugstack.domain.strategy.service.rule.tree.factory.DefaultTreeFactory;

import java.util.Date;

/**
 * @author Fuzhengwei bugstack.cn @小傅哥
 * @description 规则树接口
 *
 * 人话先说：
 * 这个接口可以先理解成“规则树里的统一节点门面”。
 * 不管你是解锁节点 rule_lock、库存节点 rule_stock，还是兜底节点 rule_luck_award，
 * 只要你想挂到规则树上参与决策，就必须遵守这一份统一协议。
 *
 * 为什么这里要抽接口，而不是让 DecisionTreeEngine 直接 if/else 调具体实现？
 * 因为规则树引擎的职责是“调度节点、推进流程”，而不是“认识每一个具体规则类”。
 * 一旦不用接口，后面每新增一个规则节点，引擎都要跟着改，主流程很快就会腐化成一大坨 if/else。
 *
 * 结合数据库真实数据，先模拟一遍你脑子里应该看到的业务流程：
 * 1. strategy_award 表里，strategy_id=100001、award_id=107 这条数据的 rule_models 是 rule_lock,rule_luck_award
 * 2. strategy_rule 表里，同一奖品 award_id=107 又配了：
 *    - rule_lock = 1        -> 抽奖 1 次后解锁
 *    - rule_luck_award = 1,100 -> 如果被规则接管，兜底奖品走 1~100 区间
 * 3. 前置责任链先抽出候选奖品 107，进入规则树后，第一个可能执行的就是 rule_lock 对应的节点实现
 * 4. 这个节点会根据 userId、strategyId、awardId 去判断：
 *    当前用户是否满足“已抽满 1 次”的条件
 * 5. 如果满足，节点返回 ALLOW，规则树引擎继续往后走
 * 6. 如果不满足，节点可以返回 TAKE_OVER，把流程接管到兜底奖品节点
 *
 * 所以你要记住：
 * 这个接口不是“随便定义一个方法”那么简单，它本质是在定义：
 * “规则树里的每个节点，最少必须接收哪些业务输入，又必须返回什么决策结果”
 *
 * 面试官视角可以这样答：
 * ILogicTreeNode 是规则树节点的统一抽象，体现的是面向接口编程和多态。
 * 引擎只依赖接口，不依赖具体节点实现，因此新增规则时只需要增加实现类并注册到 Spring，
 * 不需要修改引擎主流程，符合开闭原则。
 *
 * Java/八股绑定：
 * 1. 这里体现的是 JavaSE 的多态：父类型引用指向子类实现，引擎统一调 logic()。
 * 2. 这里也体现依赖倒置：高层模块 DecisionTreeEngine 依赖抽象 ILogicTreeNode，不依赖具体类。
 * 3. 如果面试官追问“为什么不用抽象类”，你可以回答：
 *    当前这里只约束“能力”，没有必须复用的公共字段和公共实现，所以接口更轻、更合适。
 *
 * 分层定位：
 * 这个接口必须放在 Domain 层，因为它表达的是“业务规则节点的统一行为”。
 * 如果放到 Trigger/Controller，就会把业务判断绑死在 HTTP 入口上；
 * 如果放到 Infrastructure，又会把领域规则和持久化细节搅在一起。
 *
 * @create 2024-01-27 11:14
 */
public interface ILogicTreeNode {

    /**
     * 执行单个规则树节点的决策逻辑。
     *
     * 再说一遍人话：
     * 前置责任链已经帮你挑出了一个候选奖品 awardId，现在规则树要判断“这个奖品最终能不能按原样发出去”，
     * 而这个方法就是每个规则节点真正干活的入口。
     *
     * 参数逐个带业务语义理解：
     * @param userId 当前参与抽奖的用户 ID。后续节点可能基于它查用户抽奖次数、黑名单状态、账户积分等。
     * @param strategyId 当前抽奖策略 ID。对应数据库 strategy_award、strategy_rule 表里的 strategy_id。
     * @param awardId 前置流程算出的候选奖品 ID。比如真实数据里可能是 107、108、109 这类需要解锁的奖品。
     *
     * 返回值为什么不是 boolean？
     * 因为规则节点执行后不只有“是/否”两种语义，而是至少有两层信息：
     * 1. 流程控制信息：ALLOW 放行，还是 TAKE_OVER 接管
     * 2. 业务结果信息：如果接管了，要不要给出新的奖品数据 StrategyAwardData
     *
     * 举一个真实业务模拟：
     * - 用户 user001 参与 strategyId=100001 的抽奖
     * - 前置责任链抽到了 awardId=107
     * - 当前进入 rule_lock 节点，对应 strategy_rule.rule_value = 1
     * - 如果用户累计抽奖次数 >= 1，则返回 ALLOW，说明“这个奖品解锁了，可以继续后面的库存或发奖流程”
     * - 如果用户累计抽奖次数 < 1，则返回 TAKE_OVER，说明“原奖品不给了，后面交给兜底节点处理”
     *
     * 面试官常追问：
     * 1. 为什么不用 Map<String, Object> 当参数？
     *    因为核心领域接口需要明确、稳定、可读，Map 缺少编译期约束，调用方也看不出哪些字段是必传。
     * 2. 为什么返回 DefaultTreeFactory.TreeActionEntity 这种自定义对象？
     *    因为它能把“动作码 + 奖品数据”一起表达出来，比 boolean 或 String 更完整。
     */
    DefaultTreeFactory.TreeActionEntity logic(String userId, Long strategyId, Integer awardId);

}
