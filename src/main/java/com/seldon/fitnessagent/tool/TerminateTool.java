package com.seldon.fitnessagent.tool;

import org.springframework.stereotype.Component;

import org.springframework.ai.tool.annotation.Tool;

/**
 * @author lyx-anning
 * @title: TerminateTool
 * @date 2026/10/1417:18
 */
@Component
public class TerminateTool {

  @Tool(description = """  
            Terminate the interaction when the request is met OR if the assistant cannot proceed further with the task.  
            "When you have finished all the tasks, call this tool to end the work.  
            """)
  public String doTerminate() {
    return "任务结束";
  }
}

