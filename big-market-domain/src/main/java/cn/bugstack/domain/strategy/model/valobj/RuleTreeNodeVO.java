package cn.bugstack.domain.strategy.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * @author Fuzhengwei bugstack.cn @小傅哥
 * @description 规则树节点对象
 *
 * 先说人话：
 * 这个类不是“真正执行规则的节点类”，而是“规则树里一个节点的说明书”。
 *
 * 这句话特别重要，你一定要分清：
 * - ILogicTreeNode 的实现类，例如 RuleLockLogicTreeNode，是“真正干活的人”
 * - RuleTreeNodeVO，是“这个节点在树上怎么描述、怎么连线的配置对象”
 *
 * 你可以把它理解成：
 * - ILogicTreeNode = 工人
 * - RuleTreeNodeVO = 工位说明卡
 *
 * 工位说明卡上会写：
 * 1. 这个工位属于哪棵树
 * 2. 这个工位对应哪个规则 key
 * 3. 这个工位的规则描述是什么
 * 4. 这个工位自己的规则值是什么
 * 5. 它执行完以后，有哪些出边可以走到下一个节点
 *
 * 为什么这个类很重要？
 * 因为 DecisionTreeEngine 跑树时，不是直接靠类名硬编码跳转，
 * 而是先从 RuleTreeVO 里拿到当前 RuleTreeNodeVO，再根据它的 ruleKey 去找真正的节点实现，
 * 然后再根据它的 treeNodeLineVOList 算下一跳。
 *
 * 也就是说：
 * - RuleTreeNodeVO 负责“告诉引擎当前节点长什么样”
 * - ILogicTreeNode 负责“真正执行当前节点逻辑”
 *
 * 结合真实业务数据模拟：
 * 比如 strategy_id=100001、award_id=107 这个奖品，在数据库里有：
 * - strategy_award.rule_models = rule_lock,rule_luck_award
 * - strategy_rule 里又有 rule_lock=1、rule_luck_award=1,100
 *
 * 如果把这套规则装成规则树，那么其中一个 RuleTreeNodeVO 可能就是：
 * - ruleKey = rule_lock
 * - ruleDesc = 限定用户已完成 N 次抽奖后解锁
 * - ruleValue = 1
 * - 出边 1：返回 TAKE_OVER -> rule_luck_award
 * - 出边 2：返回 ALLOW     -> rule_stock
 *
 * 所以这个类存的不是“执行代码”，而是“节点的业务描述 + 跳转关系”。
 *
 * 面试官视角可以这样答：
 * RuleTreeNodeVO 是规则树中的单节点值对象，用于描述节点的业务含义、规则值以及出边关系。
 * 它不承载具体规则执行逻辑，真正的规则执行逻辑在 ILogicTreeNode 的实现类中。
 * 这样的拆分能把“配置描述”和“行为实现”分开，便于规则树配置化扩展。
 *
 * Java/八股绑定：
 * 1. 这是典型的值对象 VO，不是数据库实体，也不是行为对象。
 * 2. 这里体现的是“数据与行为分离”：
 *    - RuleTreeNodeVO 管数据描述
 *    - ILogicTreeNode 管业务行为
 * 3. 如果面试官追问“为什么不用 Map 描述一个节点”，你可以答：
 *    自定义对象字段更清晰、编译期更安全，也更利于后续扩展。
 *
 * 分层定位：
 * 这个类放在 Domain 的 valobj 下很合理，因为它描述的是“领域内规则树节点长什么样”，
 * 而不是数据库表结构，也不是 HTTP 传输 DTO。
 *
 * @create 2024-01-27 10:48
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class RuleTreeNodeVO {

    /**
     * 规则树 ID。
     *
     * 人话：
     * 说明当前节点属于哪一棵树。
     *
     * 例如在测试代码里：
     * - treeId = 100000001
     *
     * 这个字段本质上是在表达“归属关系”，
     * 防止一个节点脱离整棵树单独漂在外面。
     */
    private Integer treeId;
    /**
     * 规则 key。
     *
     * 这是本类最关键的字段之一。
     *
     * 它不是随便起的字符串，而是“节点定义”和“节点实现”之间的桥梁。
     *
     * 例如：
     * - rule_lock
     * - rule_stock
     * - rule_luck_award
     *
     * 为什么它重要？
     * 因为 DecisionTreeEngine 在运行时会做这一步：
     * 1. 先拿到当前 RuleTreeNodeVO
     * 2. 再通过 ruleKey 去 logicTreeNodeGroup 里找真正的 ILogicTreeNode 实现
     *
     * 也就是说：
     * RuleTreeNodeVO 里写的是“这个节点应该调用谁”
     *
     * 真实例子：
     * ruleKey = "rule_lock"
     * 则引擎最终会去找 @Component("rule_lock") 对应的 RuleLockLogicTreeNode
     */
    private String ruleKey;
    /**
     * 规则描述。
     *
     * 作用：
     * 主要给开发、排障、配置阅读使用，帮助人看懂这个节点在业务上是什么意思。
     *
     * 比如测试代码里：
     * - "限定用户已完成N次抽奖后解锁"
     * - "库存处理规则"
     *
     * 注意：
     * 这个字段主要是“给人看”，不是引擎做跳转的关键字段。
     */
    private String ruleDesc;
    /**
     * 规则值。
     *
     * 这个字段是“当前节点自己的业务参数”。
     *
     * 例如：
     * - rule_lock 的 ruleValue = "1"
     *   表示抽奖 1 次后解锁
     * - rule_luck_award 的 ruleValue 未来可能对应 "1,100"
     *   表示兜底奖品规则值范围
     *
     * 为什么这里是 String，不是 int 或复杂对象？
     * 因为不同规则节点的规则值格式不一样：
     * - 有的可能是单值，如 "1"
     * - 有的可能是区间，如 "1,100"
     * - 有的可能是更复杂的枚举或拼接格式
     *
     * 所以当前作者先用 String 存“原始规则值”，再由具体节点实现自己解释如何解析这个值。
     *
     * 面试延伸：
     * 这是典型的“先存原始规则表达，再由规则节点解释执行”的设计。
     */
    private String ruleValue;

    /**
     * 当前节点的所有出边。
     *
     * 这是规则树结构里另一个非常关键的字段。
     *
     * 人话解释：
     * 当前节点执行完之后，不是固定跳到某个唯一节点，
     * 而是要看返回值命中哪一条边，再决定下一跳。
     * 这一组“可以往哪走”的信息，就存在 treeNodeLineVOList 里。
     *
     * 为什么这里是 List<RuleTreeNodeLineVO>？
     * 因为一个节点可能有多条出边。
     *
     * 例如测试代码里的 rule_lock 节点有两条边：
     * 1. TAKE_OVER -> rule_luck_award
     * 2. ALLOW     -> rule_stock
     *
     * 这就是规则树和责任链最大的区别之一：
     * - 责任链通常只有一个 next
     * - 规则树一个节点可以有多条出边
     *
     * 如果这个字段是 null 或空，通常表示：
     * 当前节点是叶子节点，跑到这里流程就结束了。
     *
     * 例如测试里的 rule_luck_award：
     * - treeNodeLineVOList = null
     * 说明它是一个收口节点。
     */
    private List<RuleTreeNodeLineVO> treeNodeLineVOList;

}
