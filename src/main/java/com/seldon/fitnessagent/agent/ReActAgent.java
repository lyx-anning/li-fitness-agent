package com.seldon.fitnessagent.agent;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.extern.slf4j.Slf4j;

/**
 * ReAct 模式抽象层：把每步固定拆成 think（是否需要行动）→ act（执行动作）两段模板方法，
 * 子类（ToolCallAgent）实现具体对接 LLM 工具调用的逻辑。
 *
 * <p>think 返回 false 表示本轮模型未请求工具，直接以 {@link #thoughtAnswer} 文本收尾，
 * 状态置 FINISHED 使基类循环退出，把对话权交还用户。
 *
 * @author lyx-anning
 * @title: ReActAgent
 * @date 2026/10/1415:22
 */
@Slf4j
@Data
@EqualsAndHashCode
public abstract class ReActAgent extends BaseAgent {

  /** 本轮模型在无工具调用时给出的最终自然语言回答（如建档引导提问），用于向外透出并结束本轮。 */
  private String thoughtAnswer;

  /**
   * 单步实现：先 think，无工具调用则透出最终文本并结束本轮；
   * think 自身异常不中断流程（降级为继续 act），避免单次 LLM 抖动杀掉整次任务。
   */
  @Override
  public String step() {
      try {
          boolean shouldAct = think();
          if (!shouldAct) {
            // 无工具调用：模型已给出本轮文本回复（提问/结论），透出它供 SSE 回显
            return thoughtAnswer != null && !thoughtAnswer.isBlank()
                    ? thoughtAnswer
                    : "思考完成，无需执行";
          }

      } catch (Exception e) {
          log.error("Error in ReActAgent step: {}", e.getMessage());
      }
    return act();
  }

  /** 思考一轮：返回 true 表示产生了工具调用需要继续 act；false 表示已给出本轮文本回答 */
  public abstract boolean think();
  
  /** 执行 think 阶段确定的动作（如工具调用），返回动作结果文本回填消息列表 */
  public abstract String act();

}
