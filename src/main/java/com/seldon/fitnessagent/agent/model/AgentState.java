package com.seldon.fitnessagent.agent.model;

/**
 * 智能体执行状态机：IDLE 起步，RUNNING 循环 step，FINISHED/ERROR 收尾。
 * BaseAgent 的 run/runWithSse 循环以本状态为终止条件，取消（SSE 断连）时由 RUNNING 转 ERROR。
 *
 * @author lyx-anning
 * @title: AgentState
 * @date 2026/10/1414:57
 */
public enum AgentState {

    /**
     * 空闲状态
     */
    IDLE,

    /**
     * 运行中状态
     */
    RUNNING,

    /**
     * 已完成状态
     */
    FINISHED,

    /**
     * 错误状态
     */
    ERROR
}
