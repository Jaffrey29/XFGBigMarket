package cn.bugstack.domain.strategy.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * @author Fuzhengwei bugstack.cn @小傅哥
 * @description 规则树对象【注意；不具有唯一ID，不需要改变数据库结果的对象，可以被定义为值对象】
 *
 * 先说人话：
 * 这个类不是“某一个规则节点”，也不是“某一条节点连线”，
 * 它是把整棵规则树兜起来的总容器。
 *
 * 你可以把它理解成“规则树总图纸”：
 * - 树叫什么名字
 * - 根节点从哪开始
 * - 全部节点有哪些
 *
 * 如果前面几个类你已经理解了，可以这样对应起来：
 * - RuleTreeVO：整棵树
 * - RuleTreeNodeVO：树上的一个节点
 * - RuleTreeNodeLineVO：节点之间的一条边
 *
 * 这 3 个类是“整体 -> 局部 -> 连接关系”的关系。
 *
 * 为什么 RuleTreeVO 特别重要？
 * 因为 DecisionTreeEngine 跑树时，第一步并不是随便找一个节点开始，
 * 而是先从 RuleTreeVO 里拿：
 * 1. 根节点是谁 treeRootRuleNode
 * 2. 所有节点定义在哪 treeNodeMap
 *
 * 也就是说，DecisionTreeEngine 实际上是按 RuleTreeVO 这份“总图纸”来运行的。
 *
 * 结合测试代码里的真实例子：
 * {@code
 * RuleTreeVO ruleTreeVO = new RuleTreeVO();
 * ruleTreeVO.setTreeId(100000001);
 * ruleTreeVO.setTreeName("决策树规则；增加dall-e-3画图模型");
 * ruleTreeVO.setTreeDesc("决策树规则；增加dall-e-3画图模型");
 * ruleTreeVO.setTreeRootRuleNode("rule_lock");
 * ruleTreeVO.setTreeNodeMap(new HashMap<String, RuleTreeNodeVO>() {{
 *     put("rule_lock", rule_lock);
 *     put("rule_stock", rule_stock);
 *     put("rule_luck_award", rule_luck_award);
 * }});
 * }
 *
 * 这一段的真实含义是：
 * - 这棵树的编号是 100000001
 * - 这棵树描述的是“增加 dall-e-3 画图模型”这组规则流程
 * - 整棵树从 rule_lock 开始跑
 * - 这棵树里一共有 3 个节点：rule_lock、rule_stock、rule_luck_award
 *
 * 再结合真实数据库语义理解：
 * 假设数据库里 strategy_id=100001、award_id=107 的奖品有：
 * - rule_lock = 1
 * - rule_luck_award = 1,100
 *
 * 那么这些零散规则如果要变成可执行的树，最后就需要被组装到一个 RuleTreeVO 里，
 * 这样引擎才能拿着这份总图纸开始执行。
 *
 * 所以你要记住：
 * RuleTreeVO 不是“行为执行者”，它是“整棵树的结构说明书”。
 *
 * 面试官视角可以这样答：
 * RuleTreeVO 是规则树整体的值对象，用于描述树的元数据、根节点以及节点集合。
 * DecisionTreeEngine 不会自己猜这棵树怎么跑，而是完全依赖 RuleTreeVO 提供的结构信息启动流程。
 * 这样的设计把“树结构定义”和“树执行逻辑”分离开了，更利于配置化扩展。
 *
 * Java/八股绑定：
 * 1. 它是值对象 VO，不是数据库实体，也不是行为类。
 * 2. Map<String, RuleTreeNodeVO> 的设计体现了哈希检索场景：通过节点名快速定位节点定义。
 * 3. 如果面试官追问“为什么不直接用 List<RuleTreeNodeVO>”，你可以答：
 *    因为运行时需要根据节点名快速定位当前节点，用 Map 比遍历 List 更直接。
 *
 * 分层定位：
 * 这个类放在 Domain 的 valobj 下很合理，因为它表达的是“领域规则树整体长什么样”，
 * 不是 HTTP DTO，也不是数据库 PO。
 *
 * @create 2024-01-27 10:45
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class RuleTreeVO {

    /**
     * 规则树 ID。
     *
     * 人话：
     * 这棵树自己的编号。
     *
     * 注意这里虽然有 ID，但当前作者依然把它定义成值对象，
     * 因为这个类更关注“树结构的整体描述”，而不是“像数据库实体那样长期维护身份和生命周期”。
     *
     * 在测试代码里：
     * - treeId = 100000001
     *
     * 这个字段主要用于标识当前讨论的是哪棵规则树，
     * 例如日志打印、调试排障时会更直观。
     */
    private Integer treeId;
    /**
     * 规则树名称。
     *
     * 作用：
     * 主要给开发和排障时阅读使用，帮助人看懂这棵树是解决什么业务问题的。
     *
     * 例如测试里：
     * - "决策树规则；增加dall-e-3画图模型"
     *
     * 它不是引擎执行所必需的核心字段，但对日志和可读性很有帮助。
     */
    private String treeName;
    /**
     * 规则树描述。
     *
     * 这是对 treeName 的进一步补充说明。
     * 一般用来描述这棵树的用途、场景或者业务背景。
     *
     * 当前测试代码里和 treeName 相同，
     * 但真实项目里两者可以分工：
     * - treeName：短名称
     * - treeDesc：详细说明
     */
    private String treeDesc;
    /**
     * 规则根节点。
     *
     * 这是全类最关键的字段之一。
     *
     * 人话解释：
     * 整棵树从哪个节点开始执行。
     *
     * DecisionTreeEngine.process(...) 里一上来就会做：
     * {@code
     * String nextNode = ruleTreeVO.getTreeRootRuleNode();
     * }
     *
     * 也就是说，没有这个字段，引擎根本不知道从哪里起步。
     *
     * 测试代码里的真实值：
     * - treeRootRuleNode = "rule_lock"
     *
     * 这表示整棵树第一步先执行 rule_lock 节点，
     * 然后再根据它返回 ALLOW 还是 TAKE_OVER 决定后面走哪条边。
     *
     * 面试官特别爱问：
     * “为什么要单独有一个根节点字段？”
     * 答案是：
     * 因为树结构不是线性链表，节点集合里可能有很多节点，
     * 必须显式告诉引擎“从哪一个节点开始”，否则无法启动流程。
     */
    private String treeRootRuleNode;

    /**
     * 规则节点集合。
     *
     * 这是“节点名 -> 节点定义”的映射表。
     *
     * 例如测试里：
     * - "rule_lock"       -> rule_lock 节点定义
     * - "rule_stock"      -> rule_stock 节点定义
     * - "rule_luck_award" -> rule_luck_award 节点定义
     *
     * 为什么这里用 Map，而不是 List？
     * 因为引擎运行时会频繁做这样的操作：
     * 1. 我现在拿到了 nextNode 的节点名
     * 2. 我需要立刻找到对应 RuleTreeNodeVO
     *
     * 这就是标准的 key-value 查找场景：
     * - key：节点名
     * - value：节点定义
     *
     * 如果用 List，就要遍历匹配节点名，代码更绕，效率也更差。
     *
     * 对应到 DecisionTreeEngine 里的真实代码：
     * {@code
     * Map<String, RuleTreeNodeVO> treeNodeMap = ruleTreeVO.getTreeNodeMap();
     * RuleTreeNodeVO ruleTreeNode = treeNodeMap.get(nextNode);
     * }
     *
     * 翻译成人话就是：
     * “先从整棵树里拿出节点索引表，再根据当前节点名找到节点说明书。”
     *
     * 所以这个字段解决的是：
     * “我知道当前应该执行哪个节点名了，那它具体长什么样？”
     */
    private Map<String, RuleTreeNodeVO> treeNodeMap;

}
