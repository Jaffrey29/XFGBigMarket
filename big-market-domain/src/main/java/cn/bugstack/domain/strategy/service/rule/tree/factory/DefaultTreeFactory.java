package cn.bugstack.domain.strategy.service.rule.tree.factory;

import cn.bugstack.domain.strategy.model.valobj.RuleLogicCheckTypeVO;
import cn.bugstack.domain.strategy.model.valobj.RuleTreeVO;
import cn.bugstack.domain.strategy.service.rule.tree.ILogicTreeNode;
import cn.bugstack.domain.strategy.service.rule.tree.factory.engine.IDecisionTreeEngine;
import cn.bugstack.domain.strategy.service.rule.tree.factory.engine.impl.DecisionTreeEngine;
import lombok.*;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * @author Fuzhengwei bugstack.cn @小傅哥
 * @description 规则树工厂
 *
 * 先说人话：
 * 这个类你可以理解成“规则树的装配车间 + 结果对象定义处”。
 * 它自己不负责真正执行业务规则，真正干活的是 DecisionTreeEngine 和各个 ILogicTreeNode 节点；
 * 它负责两件事：
 * 1. 把 Spring 容器里已经注册好的规则节点收拢起来
 * 2. 对外提供一个统一开树入口 openLogicTree(...)，返回规则树执行器
 *
 * 你要特别注意一个初学者很容易混淆的点：
 * 这个类叫 Factory，不代表它“很高级”，它只是把“创建对象”这件事集中管理起来。
 * 目的不是炫技，而是避免业务代码到处 new DecisionTreeEngine(...)。
 *
 * 结合真实业务数据，脑子里要有这样的流转画面：
 * 1. strategy_award 表里，strategy_id=100001、award_id=107 的奖品挂了 rule_models=rule_lock,rule_luck_award
 * 2. strategy_rule 表里，这个奖品又配置了：
 *    - rule_lock = 1
 *    - rule_luck_award = 1,100
 * 3. 后续如果系统已经把这些规则信息组装成一棵 RuleTreeVO
 * 4. 那么业务代码不应该自己去 new DecisionTreeEngine，再自己手动塞节点 Map
 * 5. 而是交给这个工厂：openLogicTree(ruleTreeVO)
 * 6. 工厂内部把“节点注册表 + 当前规则树配置”一起交给引擎，最终返回一个可执行的规则树引擎
 *
 * 所以从职责上说：
 * - RuleTreeVO 负责“描述树长什么样”
 * - ILogicTreeNode 负责“描述节点能干什么”
 * - DecisionTreeEngine 负责“真正跑树”
 * - DefaultTreeFactory 负责“把跑树需要的东西组装好”
 *
 * 面试官视角可以这样答：
 * DefaultTreeFactory 是规则树引擎的创建工厂，核心价值是收口对象创建逻辑。
 * 它把 Spring 注入的 Map<String, ILogicTreeNode> 作为节点注册表保存起来，
 * 当业务传入 RuleTreeVO 时，工厂统一创建 DecisionTreeEngine，避免上层业务直接依赖具体引擎实现。
 *
 * Java/八股绑定：
 * 1. 这里体现的是工厂模式，重点不是背定义，而是理解“创建逻辑收口”。
 * 2. 这里也体现依赖注入：Map<String, ILogicTreeNode> 不是自己 new 的，而是 Spring 自动注入的。
 * 3. Map<String, ILogicTreeNode> 的设计体现了多态 + 哈希检索：
 *    key 是规则编码，value 是节点实现，引擎运行时可以 O(1) 定位节点。
 *
 * 分层定位：
 * 这个类在 Domain 层，而不是 Trigger/Infrastructure。
 * 因为它关心的是“规则树引擎怎么被装配和打开”，属于领域规则执行体系的一部分；
 * 它不处理 HTTP 请求，也不直接查库。
 *
 * @create 2024-01-27 11:28
 */
@Service
public class DefaultTreeFactory {

    /**
     * 规则节点注册表。
     *
     * 人话解释：
     * Spring 启动时，会把所有实现了 ILogicTreeNode 的 Bean 都找出来，
     * 再按照 BeanName -> Bean 实例 的形式注入成一个 Map。
     *
     * 例如当前项目里大概会形成这样的结构：
     * - "rule_lock"       -> RuleLockLogicTreeNode
     * - "rule_stock"      -> RuleStockLogicTreeNode
     * - "rule_luck_award" -> RuleLuckAwardLogicTreeNode
     *
     * 这就是为什么后面规则树引擎不需要写一堆 if/else：
     * 只要知道当前节点的 ruleKey，就能直接去 Map 里找到对应节点实现。
     *
     * 面试延伸：
     * 如果面试官问“为什么不用 List<ILogicTreeNode>？”
     * 你可以答：因为运行时是按 ruleKey 精确找节点，不是遍历所有节点逐个匹配；
     * 用 Map 更符合 key-value 查找场景，平均时间复杂度更优。
     */
    private final Map<String, ILogicTreeNode> logicTreeNodeGroup;

    /**
     * 构造器注入规则节点注册表。
     *
     * 来源说明：
     * - Map 是 JDK 的 java.util.Map
     * - ILogicTreeNode 是项目自定义的规则节点接口
     * - 这不是手写配置文件注入，而是 Spring 按类型自动装配
     *
     * 为什么用构造器注入，而不是字段上直接 @Resource / @Autowired？
     * 1. 依赖更明确，类一初始化就必须拿到这个注册表
     * 2. final 字段更安全，表达“创建后不可变”
     * 3. 更符合现在主流的大厂代码规范
     */
    public DefaultTreeFactory(Map<String, ILogicTreeNode> logicTreeNodeGroup) {
        this.logicTreeNodeGroup = logicTreeNodeGroup;
    }

    /**
     * 打开一棵规则树，返回对应的执行引擎。
     *
     * 人话翻译：
     * 你可以把这个方法理解成“把规则树图纸交给装配车间，然后领回一台可以跑的机器”。
     *
     * 这里的输入和输出要特别会讲：
     * @param ruleTreeVO 规则树的结构描述。它告诉工厂：
     *                   - 根节点是谁
     *                   - 一共有多少节点
     *                   - 节点之间怎么连
     * @return IDecisionTreeEngine 规则树执行器。业务层拿到它之后，就可以调用 process(...) 真正执行规则树。
     *
     * 用真实业务模拟一下：
     * 假设业务侧已经根据 strategy_id=100001、award_id=107 的规则配置，组装好了这样一棵树：
     * - 根节点：rule_lock
     * - rule_lock 放行 -> rule_stock
     * - rule_lock 接管 -> rule_luck_award
     * - rule_stock 接管 -> rule_luck_award
     *
     * 那么这里 openLogicTree(ruleTreeVO) 做的事情就是：
     * 1. 拿到这棵树的结构定义
     * 2. 再结合 Spring 容器里已经注册好的 rule_lock / rule_stock / rule_luck_award 节点实现
     * 3. 拼成一个 DecisionTreeEngine
     * 4. 最后把这台“能执行规则树的引擎”返回给业务侧
     *
     * 为什么返回接口 IDecisionTreeEngine，而不是直接返回 DecisionTreeEngine？
     * 这是典型的“面向抽象编程”：
     * - 上层业务只关心“我能不能执行规则树”
     * - 不关心底层具体是哪个实现类
     * 这样以后如果引擎实现需要替换、增强、加代理，调用方改动更小。
     *
     * 写不出来时怎么想：
     * 1. 先问自己：跑树需要哪两样东西？答案是“节点注册表 + 树结构配置”
     * 2. 再问自己：这两样东西组合完之后应该得到什么？答案是“树执行器”
     * 3. 所以自然就能写出 openLogicTree(ruleTreeVO) 这样的工厂方法
     */
    public IDecisionTreeEngine openLogicTree(RuleTreeVO ruleTreeVO) {
        return new DecisionTreeEngine(logicTreeNodeGroup, ruleTreeVO);
    }

    /**
     * 决策树节点动作实体。
     *
     * 这个类是本节特别值得你停下来理解的地方。
     * 因为它决定了“节点执行后，到底返回什么给引擎”。
     *
     * 为什么不能只返回 boolean？
     * 因为 boolean 只能表达“是/否”，但节点执行后的结果至少有两层语义：
     * 1. 流程语义：当前节点是 ALLOW 放行，还是 TAKE_OVER 接管
     * 2. 数据语义：如果接管了，要不要给出新的奖品数据
     *
     * 真实业务模拟：
     * - rule_lock 节点可能返回 ALLOW，表示奖品解锁了，继续后面的流程
     * - rule_luck_award 节点可能返回 TAKE_OVER + StrategyAwardData(awardId=101, awardRuleValue=1,100)
     *   表示原中奖结果不再继续，改由兜底奖品接管
     *
     * 所以 TreeActionEntity 本质上是：
     * “节点动作码 + 节点可能产出的业务结果”的统一封装对象。
     *
     * 面试官喜欢问：
     * “为什么这里不用 String code 或者直接返回奖品对象？”
     * 回答重点：
     * - 只用 String，表达不完整
     * - 只返回奖品对象，表达不了 ALLOW 这种继续放行的语义
     * - 封装成独立动作实体，扩展性更好
     */
    @Data
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class TreeActionEntity {
        /**
         * 当前节点的规则判断结果。
         *
         * 对应枚举 RuleLogicCheckTypeVO：
         * - ALLOW     -> 放行，继续走后续节点
         * - TAKE_OVER -> 接管，后续流程按规则节点产出的结果走
         */
        private RuleLogicCheckTypeVO ruleLogicCheckType;
        /**
         * 当前节点如果接管了流程，附带返回的奖品数据。
         *
         * 注意：
         * 不是每个节点都会返回这个对象。
         * 例如 rule_lock 这种“只做判断”的节点，可能只返回 ALLOW / TAKE_OVER；
         * 而 rule_luck_award 这种“给兜底结果”的节点，才更可能携带具体奖品数据。
         */
        private StrategyAwardData strategyAwardData;
    }

    /**
     * 规则树内部流转的奖品数据。
     *
     * 人话理解：
     * 这个类不是给前端返回的 VO，也不是数据库 PO，
     * 它只是规则树内部在节点之间传递的一个“小包裹”。
     *
     * 为什么要单独定义这个类，而不是直接传 Integer awardId？
     * 因为后续规则节点在接管流程时，可能不只要返回一个奖品 ID，
     * 还可能要返回与奖品相关的规则值，比如兜底区间、权重范围、补偿信息。
     * 所以这里从一开始就没有把返回结果收窄成单字段，而是留成一个对象。
     *
     * 真实数据映射：
     * - awardId = 101
     * - awardRuleValue = "1,100"
     *
     * 这在当前项目里可以理解成：
     * 原本你抽到了 107，但因为 rule_lock 或后续规则接管，
     * 最终规则树决定给你一个兜底奖品 101，并附带它的规则值 1,100。
     *
     * 八股补课：
     * 这就是“为什么业务系统里经常要定义小对象，而不是到处传 Map/String/Object”。
     * 自定义对象的优势是：
     * 1. 字段语义清晰
     * 2. 编译期有约束
     * 3. 后续扩展字段不会把调用方搞乱
     */
    @Data
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class StrategyAwardData {
        /** 抽奖奖品ID - 内部流转使用 */
        private Integer awardId;
        /** 抽奖奖品规则 */
        private String awardRuleValue;
    }

}
