package cn.bugstack.domain.strategy.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * @author Fuzhengwei bugstack.cn @小傅哥
 * @description 规则树节点指向线对象。用于衔接 from->to 节点链路关系
 *
 * 先说人话：
 * 如果 RuleTreeNodeVO 是“树上的节点说明书”，
 * 那么 RuleTreeNodeLineVO 就是“节点和节点之间的路由规则”。
 *
 * 你一定要先建立这个画面：
 * - RuleTreeVO：整棵树
 * - RuleTreeNodeVO：树上的一个节点
 * - RuleTreeNodeLineVO：节点之间的一条边
 *
 * 为什么规则树能分叉？
 * 不是因为节点类里写死了 if/else 跳转，
 * 而是因为每个节点都可以挂多条 RuleTreeNodeLineVO，
 * 引擎会根据当前节点返回值去匹配哪条边命中，然后决定下一跳。
 *
 * 所以这个类的本质作用是：
 * “定义当前节点在什么条件下，应该走到哪个下一个节点”
 *
 * 结合测试代码里的真实树结构，你脑子里要能看到这样一条边：
 * 1. rule_lock --(TAKE_OVER)--> rule_luck_award
 * 2. rule_lock --(ALLOW)------> rule_stock
 * 3. rule_stock --(TAKE_OVER)--> rule_luck_award
 *
 * 这里的“(TAKE_OVER)”和“(ALLOW)”其实就对应这个类里的限制条件。
 *
 * 再结合数据库真实业务语义模拟：
 * - strategy_id=100001、award_id=107 的奖品挂了 rule_lock 和 rule_luck_award
 * - 如果 rule_lock 节点根据 ruleValue=1 判断用户未满足解锁条件
 * - 它可能返回 TAKE_OVER
 * - 那引擎就会在 rule_lock 的所有边里，找到“限制值 = TAKE_OVER”的那条边
 * - 然后顺着这条边跳到 rule_luck_award
 *
 * 所以要记住：
 * 节点决定“我这一步的判断结果是什么”
 * 边决定“这个判断结果应该把流程带到哪里”
 *
 * 面试官视角可以这样答：
 * RuleTreeNodeLineVO 是规则树中的连线值对象，用于描述节点之间的有条件跳转关系。
 * 它至少要表达 3 件事：从哪个节点来、到哪个节点去、在什么条件下能走这条边。
 * 这样规则树的分支关系就从代码硬编码变成了结构化配置。
 *
 * Java/八股绑定：
 * 1. 这也是值对象 VO，不是行为对象。
 * 2. 它承载的是“边的元数据”，不是边的执行逻辑。
 * 3. 如果后面规则比较类型越来越复杂，可以把“边命中逻辑”继续抽成策略，而这个类继续只负责描述数据。
 *
 * 分层定位：
 * 这个类属于 Domain 层的值对象，因为它描述的是“领域规则树的边怎么连”。
 * 它不是数据库 PO，也不是接口 DTO。
 *
 * @create 2024-01-27 10:49
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class RuleTreeNodeLineVO {

    /**
     * 规则树 ID。
     *
     * 人话：
     * 当前这条边属于哪棵树。
     *
     * 它的作用和 RuleTreeNodeVO 里的 treeId 类似，表达“归属关系”，
     * 防止边脱离树结构孤立存在。
     *
     * 例如测试代码里统一是：
     * - treeId = 100000001
     */
    private Integer treeId;
    /**
     * 起始节点。
     *
     * 也就是：这条边是从哪个节点出来的。
     *
     * 例如：
     * - ruleNodeFrom = "rule_lock"
     *
     * 这表示：
     * 当前边是 rule_lock 节点执行完之后，可能走出的其中一条路线。
     *
     * 你可以把它理解成“箭头起点”。
     */
    private String ruleNodeFrom;
    /**
     * 目标节点。
     *
     * 也就是：如果当前边命中，流程要跳到哪个节点。
     *
     * 例如：
     * - ruleNodeTo = "rule_stock"
     * - ruleNodeTo = "rule_luck_award"
     *
     * 你可以把它理解成“箭头终点”。
     */
    private String ruleNodeTo;
    /**
     * 限定类型。
     *
     * 作用：
     * 说明这条边的命中条件，要用什么比较方式来判断。
     *
     * 当前枚举 RuleLimitTypeVO 里定义了：
     * - EQUAL  等于
     * - GT     大于
     * - LT     小于
     * - GE     大于等于
     * - LE     小于等于
     * - ENUM   枚举范围
     *
     * 但你要注意当前第8节的真实代码状态：
     * DecisionTreeEngine.decisionLogic(...) 里目前只真正实现了 EQUAL，
     * 其他比较类型只是先把枚举定义好了，还没补完整逻辑。
     *
     * 所以这里也能看出作者的设计顺序：
     * 先把“边上可能需要哪些比较类型”这个模型留好，
     * 再逐步补具体实现。
     *
     * 面试官追问点：
     * 为什么这里不直接写死 if (code.equals("0000"))？
     * 因为那样边的比较能力就写死在代码里了，不利于后续扩展更多比较类型。
     */
    private RuleLimitTypeVO ruleLimitType;
    /**
     * 限定值。
     *
     * 这是“边命中的目标条件值”。
     *
     * 当前项目里，它的类型是 RuleLogicCheckTypeVO，
     * 也就是说，当前边的命中条件是基于“节点返回码”来判断的。
     *
     * 例如：
     * - ruleLimitValue = TAKE_OVER
     * - ruleLimitValue = ALLOW
     *
     * 搭配上面的 ruleLimitType = EQUAL，
     * 它的完整语义其实就是：
     * - 如果当前节点返回码 == TAKE_OVER，就走这条边
     * - 如果当前节点返回码 == ALLOW，就走那条边
     *
     * 测试代码里的真实例子：
     * 1. rule_lock -> rule_luck_award
     *    限定值是 TAKE_OVER
     * 2. rule_lock -> rule_stock
     *    限定值是 ALLOW
     *
     * 这就是为什么 DecisionTreeEngine 在 process() 里会做这一步：
     * nextNode(ruleLogicCheckTypeVO.getCode(), ruleTreeNode.getTreeNodeLineVOList())
     *
     * 翻译成人话就是：
     * “拿当前节点的返回码，去当前节点所有边里找匹配的那一条。”
     */
    private RuleLogicCheckTypeVO ruleLimitValue;

}
