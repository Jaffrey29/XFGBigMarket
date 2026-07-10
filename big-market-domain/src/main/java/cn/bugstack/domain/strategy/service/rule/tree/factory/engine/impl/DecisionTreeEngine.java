package cn.bugstack.domain.strategy.service.rule.tree.factory.engine.impl;

import cn.bugstack.domain.strategy.model.valobj.*;
import cn.bugstack.domain.strategy.service.rule.tree.ILogicTreeNode;
import cn.bugstack.domain.strategy.service.rule.tree.factory.DefaultTreeFactory;
import cn.bugstack.domain.strategy.service.rule.tree.factory.engine.IDecisionTreeEngine;
import lombok.extern.slf4j.Slf4j;

import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * @author Fuzhengwei bugstack.cn @小傅哥
 * @description 决策树引擎
 *
 * 先说人话：
 * 这个类就是第8节规则树模型里真正“让树跑起来”的发动机。
 * 前面你已经看过：
 * - ILogicTreeNode：定义“树上的每个节点要长成什么样”
 * - DefaultTreeFactory：负责把节点注册表和树配置装配成一个引擎
 * 而这个类负责的是最后一步：
 * “从根节点出发，执行当前节点，根据返回结果选择下一跳，直到整棵树走完”
 *
 * 这也是它和责任链最本质的区别：
 * - 责任链：下一个节点基本是固定顺序的，链路关系天然写在 appendNext 里
 * - 决策树：下一个节点不是固定的，要看当前节点执行后的结果码再决定跳哪一条边
 *
 * 结合真实数据库数据，把这段流程先在脑子里跑一遍：
 * 1. strategy_award 表里，strategy_id=100001、award_id=107 的 rule_models 是 rule_lock,rule_luck_award
 * 2. strategy_rule 表里，这个奖品又配置了：
 *    - rule_lock = 1        -> 抽奖 1 次后解锁
 *    - rule_luck_award = 1,100 -> 兜底奖品规则值
 * 3. 假设前置责任链已经抽出了候选奖品 107
 * 4. 业务侧根据这些规则装出一棵树：
 *    - 根节点：rule_lock
 *    - rule_lock 返回 ALLOW     -> 进入 rule_stock
 *    - rule_lock 返回 TAKE_OVER -> 进入 rule_luck_award
 *    - rule_stock 返回 TAKE_OVER -> 进入 rule_luck_award
 * 5. DecisionTreeEngine 做的事就是：
 *    - 先拿根节点 rule_lock
 *    - 执行 rule_lock 对应的节点实现
 *    - 如果返回 ALLOW，就走到 rule_stock
 *    - 如果返回 TAKE_OVER，就走到 rule_luck_award
 *    - 一直执行到没有下一个节点为止
 *
 * 面试官视角可以这样答：
 * DecisionTreeEngine 是规则树的执行器，负责根据 RuleTreeVO 描述的树结构和节点执行结果驱动流程跳转。
 * 它本身不关心某个具体业务规则怎么判断，而是统一调度各个 ILogicTreeNode，
 * 再结合节点返回的 RuleLogicCheckTypeVO 和连线配置计算下一跳。
 *
 * Java/八股绑定：
 * 1. 这里体现多态：引擎只认 ILogicTreeNode 接口，不认具体节点类。
 * 2. 这里体现 Map 的典型使用场景：通过 ruleKey O(1) 找节点。
 * 3. 这里体现“状态机/流程引擎”的雏形：当前状态 + 条件 -> 下一状态。
 * 4. 面试如果问“为什么不用递归”，你可以答：当前模型是顺着 nextNode 持续推进，
 *    while 循环更直接，认知负担更低，也便于后续加日志和排障。
 *
 * 分层定位：
 * 这个类必须在 Domain 层，因为它负责的是“业务规则流程如何推进”。
 * 它不处理 HTTP，不处理请求参数协议，也不直接查库。
 *
 * @create 2024-01-27 11:34
 */
@Slf4j
public class DecisionTreeEngine implements IDecisionTreeEngine {

    /**
     * 规则节点注册表。
     *
     * 人话解释：
     * 这是“规则编码 -> 节点实现”的快速查找表。
     * 例如：
     * - rule_lock       -> RuleLockLogicTreeNode
     * - rule_stock      -> RuleStockLogicTreeNode
     * - rule_luck_award -> RuleLuckAwardLogicTreeNode
     *
     * 为什么必须是 Map？
     * 因为引擎运行时拿到的是当前节点上的 ruleKey，
     * 它需要根据 ruleKey 快速找到具体节点实现，而不是遍历一堆节点慢慢比。
     */
    private final Map<String, ILogicTreeNode> logicTreeNodeGroup;

    /**
     * 当前要执行的规则树定义。
     *
     * 这个对象里装的是“树的图纸”：根节点，节点，出边
     * - 根节点是谁
     * - 所有节点都有哪些
     * - 每个节点的出边怎么连
     *
     * 你可以把它理解成：
     * logicTreeNodeGroup 是“零件仓库”
     * ruleTreeVO 是“装配图纸”
     * 当前引擎则是“按图纸调用零件的执行器”
     */
    private final RuleTreeVO ruleTreeVO;

    /**
     * 构造器注入执行规则树所需的两类核心信息。
     *
     * 写不出来时的思考顺序：
     * 1. 跑树需要什么？答案是“节点实现集合 + 树结构配置”
     * 2. 节点实现集合来自 Spring 注入的 Map
     * 3. 树结构配置来自业务传入的 RuleTreeVO
     * 4. 所以构造器自然就接这两个参数
     *
     * 把“跑树需要什么”再翻译成人话：
     *
     * 第一类：节点实现集合 logicTreeNodeGroup
     * - 它解决的是“轮到某个节点时，到底由哪个 Java 类来干活”
     * - 例如：
     *   - "rule_lock"       -> RuleLockLogicTreeNode
     *   - "rule_stock"      -> RuleStockLogicTreeNode
     *   - "rule_luck_award" -> RuleLuckAwardLogicTreeNode
     * - 没有这份集合，就算你知道当前应该执行 rule_lock，你也找不到真正的 Java 实现类去调用 logic(...)
     *
     * 第二类：树结构配置 ruleTreeVO
     * - 它解决的是“这棵树从哪开始、每一步往哪跳”
     * - 例如：
     *   - 根节点是 rule_lock
     *   - rule_lock 返回 ALLOW 时跳到 rule_stock
     *   - rule_lock 返回 TAKE_OVER 时跳到 rule_luck_award
     * - 没有这份配置，就算你手里有一堆节点实现类，
     *   你也不知道应该先执行谁、后执行谁
     *
     * 所以“跑树需要节点实现集合 + 树结构配置”的真正含义是：
     * - logicTreeNodeGroup 解决“谁来干活”
     * - ruleTreeVO 解决“按什么路线干活”
     * 两者缺一不可。
     *
     * 这 4 行是不是构造函数？是的。
     * 判断一个方法是不是构造函数，你就看两个特征：
     * 1. 方法名和类名一模一样，这里都是 DecisionTreeEngine
     * 2. 它没有返回值类型，前面不会写 void、String、int 这些
     *
     * 构造函数的作用是什么？
     * 不是“跑树”，而是“创建引擎对象时，把它运行所需的原材料装进去”。
     * 也就是：
     * - 把节点注册表装进当前引擎对象
     * - 把树结构配置装进当前引擎对象
     * 这样后面 process(...) 才有材料可用。
     *
     * 这里的 this 是什么意思？
     * this 是 Java 关键字，表示“当前这个对象自己”。
     *
     * 例如：
     * this.logicTreeNodeGroup = logicTreeNodeGroup;
     *
     * 左边 this.logicTreeNodeGroup：
     * - 指的是“当前这个 DecisionTreeEngine 对象里的成员变量”
     *
     * 右边 logicTreeNodeGroup：
     * - 指的是“外面传进来的构造函数参数”
     *
     * 这一句翻译成人话就是：
     * “把外面传进来的节点注册表，保存到当前引擎对象自己的成员变量里。”
     *
     * this.ruleTreeVO = ruleTreeVO; 也是同理：
     * “把外面传进来的树配置，保存到当前引擎对象自己的成员变量里。”
     *
     * 什么叫“构造注入”？
     * 就是在创建对象的时候，通过构造函数把它依赖的东西传进来。
     *
     * 这里的依赖就是：
     * - Map<String, ILogicTreeNode> logicTreeNodeGroup
     * - RuleTreeVO ruleTreeVO
     *
     * 所以这段代码就是标准的构造注入。
     *
     * 为什么要用构造注入，而不是先 new 一个空对象，再慢慢 set？
     * 因为构造注入有 3 个核心好处：
     * 1. 依赖明确：别人一看构造函数，就知道这个类跑起来必须依赖什么
     * 2. 更安全：对象一创建就处于“可用状态”，不会出现忘记 set 的半成品对象
     * 3. 更符合不可变设计：成员变量可以用 final 修饰，表达“创建后不应该被随便改”
     *
     * 如果没有这个构造函数，会怎么样？
     *
     * 情况 1：你删掉构造函数，但成员变量还是 final
     * - 代码直接编译不过
     * - 因为 final 字段要求在构造阶段就完成赋值
     *
     * 情况 2：你把 final 去掉，再无参 new 一个对象
     * - 代码可能能编译
     * - 但运行时大概率空指针
     * - 因为 process() 里会用到 logicTreeNodeGroup 和 ruleTreeVO，
     *   如果它们没被初始化，就是 null
     *
     * 反例：危险写法
     * {@code
     * public class DecisionTreeEngine {
     *     private Map<String, ILogicTreeNode> logicTreeNodeGroup;
     *     private RuleTreeVO ruleTreeVO;
     *
     *     public DecisionTreeEngine() {
     *     }
     * }
     * }
     *
     * 这样的问题是：
     * - 对象虽然 new 出来了
     * - 但它内部什么都没有
     * - 一调用 process()，就可能在 ruleTreeVO.getTreeRootRuleNode() 这里直接空指针
     *
     * 正例：当前这种写法
     * {@code
     * public DecisionTreeEngine(Map<String, ILogicTreeNode> logicTreeNodeGroup, RuleTreeVO ruleTreeVO) {
     *     this.logicTreeNodeGroup = logicTreeNodeGroup;
     *     this.ruleTreeVO = ruleTreeVO;
     * }
     * }
     *
     * 这种写法的好处是：
     * - 只要对象能创建成功，说明这两个核心依赖一定已经具备
     * - 后面 process() 就能放心使用
     *
     * 再给你一个非常实用的判断口诀：
     * - 构造函数：对象出生时的“装配入口”
     * - this：当前对象自己
     * - 构造注入：对象出生时，把它活下去必须的依赖一起喂进去
     *
     * 面试官问到这里，你可以这样答：
     * 这段是 DecisionTreeEngine 的构造函数，作用是在创建引擎对象时，
     * 把规则节点注册表和当前规则树配置注入进去。
     * this 表示当前对象本身，左边是成员变量，右边是构造参数。
     * 这种写法属于构造注入，好处是依赖明确、对象创建后立即可用，也更适合配合 final 字段做不可变设计。
     */
    public DecisionTreeEngine(Map<String, ILogicTreeNode> logicTreeNodeGroup, RuleTreeVO ruleTreeVO) {
        this.logicTreeNodeGroup = logicTreeNodeGroup;
        this.ruleTreeVO = ruleTreeVO;
    }

    /**
     * 执行整棵规则树。
     *
     * 这是全类最核心的方法，你一定要会口述它的流程。
     *
     * 人话版一句话总结：
     * 从根节点开始，执行当前节点，根据节点返回码匹配边，再跳到下一个节点，直到没有节点可跳。
     *
     * 入参的业务语义：
     * @param userId 当前参与抽奖的用户 ID
     * @param strategyId 当前抽奖策略 ID，对应 strategy_award / strategy_rule 表中的 strategy_id
     * @param awardId 前置责任链阶段选出的候选奖品 ID
     *
     * 返回值的业务语义：
     * 返回规则树最终产出的奖品数据。
     * 注意这里不是“当前奖品 ID”，而是“规则树跑完后最终认定的奖品数据”，
     * 所以它可能是原奖品，也可能是被规则接管后的兜底奖品。
     *
     * 用真实数据模拟：
     * - userId = user001
     * - strategyId = 100001
     * - awardId = 107
     * - rule_lock 的真实规则值 = 1
     * - rule_luck_award 的真实规则值 = 1,100
     *
     * 如果用户已经满足“抽奖满 1 次”：
     * 1. 根节点 rule_lock 返回 ALLOW
     * 2. 引擎根据 ALLOW 走到 rule_stock
     * 3. 如果库存又没问题，可能继续保留原中奖结果
     *
     * 如果用户还没满足“抽奖满 1 次”：
     * 1. rule_lock 返回 TAKE_OVER
     * 2. 引擎根据 TAKE_OVER 直接跳到 rule_luck_award
     * 3. 兜底节点返回 awardId=101、awardRuleValue=1,100
     * 4. 整棵树结束，最终返回兜底奖品数据
     *
     * 面试常问：
     * 1. 为什么用 while，不用 for？
     *    因为这里不是固定次数循环，而是“只要还有 nextNode 就继续推进”的流程型循环。
     * 2. 为什么不是递归？
     *    因为当前树执行本质是线性推进当前节点到下一节点，while 更直白，也更容易排障。
     */
    @Override
    public DefaultTreeFactory.StrategyAwardData process(String userId, Long strategyId, Integer awardId) {
        // 保存规则树运行过程中“最后一次被节点产出的奖品数据”。
        // 初始为 null，说明当前还没有任何节点接管并给出奖品结果。
        DefaultTreeFactory.StrategyAwardData strategyAwardData = null;

        // 获取基础信息
        // nextNode 不是“返回码”，而是“下一次要执行的节点名”。
        // 一开始它等于根节点名称，例如 rule_lock。
        String nextNode = ruleTreeVO.getTreeRootRuleNode();
        // treeNodeMap 是“节点名 -> 节点定义”的映射表，用来从树结构里定位当前节点。
        Map<String, RuleTreeNodeVO> treeNodeMap = ruleTreeVO.getTreeNodeMap();

        // 获取起始节点「根节点记录了第一个要执行的规则」
        RuleTreeNodeVO ruleTreeNode = treeNodeMap.get(nextNode);
        // 只要 nextNode 还存在，就说明规则树还有节点要执行。
        while (null != nextNode) {
            // 获取决策节点
            // 这里做的是“两段定位”：
            // 1. 先通过 treeNodeMap.get(nextNode) 找到当前节点定义
            // 2. 再通过节点定义里的 ruleKey 去逻辑节点注册表里找真正的执行类
            ILogicTreeNode logicTreeNode = logicTreeNodeGroup.get(ruleTreeNode.getRuleKey());
            String ruleValue = ruleTreeNode.getRuleValue();

            // 决策节点计算
            // 节点本身只关心自己的业务判断，引擎只关心拿结果。
            DefaultTreeFactory.TreeActionEntity logicEntity = logicTreeNode.logic(userId, strategyId, awardId);
            // ruleLogicCheckTypeVO 是本次节点执行后的动作码，例如 ALLOW / TAKE_OVER。
            RuleLogicCheckTypeVO ruleLogicCheckTypeVO = logicEntity.getRuleLogicCheckType();
            // 如果节点接管并返回了奖品数据，这里会更新最终结果。
            strategyAwardData = logicEntity.getStrategyAwardData();
            // 这条日志的价值非常高：
            // 线上排障时，你可以借它看到“当前树、当前节点、当前返回码”。
            log.info("决策树引擎【{}】treeId:{} node:{} code:{}", ruleTreeVO.getTreeName(), ruleTreeVO.getTreeId(), nextNode, ruleLogicCheckTypeVO.getCode());

            // 获取下个节点
            // 这里是规则树和责任链最大的不同点：
            // 责任链的下一个节点通常是固定指针；
            // 决策树的下一个节点，要根据“当前返回码 + 当前节点的出边配置”动态计算。
            nextNode = nextNode(ruleLogicCheckTypeVO.getCode(), ruleTreeNode.getTreeNodeLineVOList());
            // 切换到下一个节点定义，准备进入下一轮循环。
            ruleTreeNode = treeNodeMap.get(nextNode);
        }

        // 返回最终结果
        // 如果整个流程中都没有任何节点产出奖品数据，这里可能返回 null。
        return strategyAwardData;
    }

    /**
     * 根据当前节点返回码，计算下一跳节点。
     *
     * 这个方法你可以理解成“走边逻辑”。
     * 当前节点执行完之后，不是直接写死跳到谁，而是：
     * 拿当前返回码去和当前节点的每一条边做匹配，命中哪条边，就跳哪条边。
     *
     * 参数解释：
     * @param matterValue 当前节点执行后的结果值。现在实际上传进来的是 RuleLogicCheckTypeVO 的 code，比如 0000 / 0001
     * @param treeNodeLineVOList 当前节点的所有出边
     *
     * 为什么如果没有出边就直接返回 null？因为这意味着当前节点是叶子节点，树执行到这里自然结束。因为叶子节点没有出边，所以直接返回 null。
     *
     * 面试可答：
     * nextNode(...) 的作用是把“节点执行结果”翻译成“下一跳节点名”，
     * 是规则树动态分支的关键，不是简单取一个固定 next 指针。
     */
    public String nextNode(String matterValue, List<RuleTreeNodeLineVO> treeNodeLineVOList) {
        if (null == treeNodeLineVOList || treeNodeLineVOList.isEmpty()) return null;
        for (RuleTreeNodeLineVO nodeLine : treeNodeLineVOList) {
            if (decisionLogic(matterValue, nodeLine)) {
                return nodeLine.getRuleNodeTo();
            }
        }
        // 走到这里说明：当前节点有出边，但没有任何一条边被命中。
        // 这通常是树配置错误，或者节点返回码和边配置不一致。
        throw new RuntimeException("决策树引擎，nextNode 计算失败，未找到可执行节点！");
    }

    /**
     * 判断当前返回值是否命中某一条边的条件。
     *
     * 现在的实现非常关键，但也要看出它还只是“第一版骨架”：
     * 当前只真正实现了 EQUAL，其他比较规则先占位，还没补完。
     *
     * 以当前项目为例：
     * - matterValue 可能是 "0000"（ALLOW）
     * - 某条边 nodeLine.getRuleLimitValue().getCode() 也可能是 "0000"
     * - 如果两者相等，就说明该走这条边
     *
     * 这就是“当前节点返回码 -> 匹配边 -> 决定下一节点”的具体实现点。
     *
     * 八股绑定：
     * 这里其实已经有“策略模式/规则引擎”的味道了。
     * 如果后面比较规则越来越复杂，可以继续把 EQUAL、GT、LT 这些判断拆出去做成独立策略。
     */
    public boolean decisionLogic(String matterValue, RuleTreeNodeLineVO nodeLine) {
        switch (nodeLine.getRuleLimitType()) {
            case EQUAL:
                // 当前版本只支持“返回码相等则命中该边”。
                return matterValue.equals(nodeLine.getRuleLimitValue().getCode());
            // 以下规则暂时不需要实现
            case GT:
            case LT:
            case GE:
            case LE:
            default:
                // 当前未支持的比较类型统一返回 false。
                return false;
        }
    }

}
