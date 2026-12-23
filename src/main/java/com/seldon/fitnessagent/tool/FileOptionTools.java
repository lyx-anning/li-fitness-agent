package com.seldon.fitnessagent.tool;

import org.springframework.stereotype.Component;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.io.IORuntimeException;
import com.seldon.fitnessagent.constant.FileConst;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/**
 * @author lyx-anning
 * @title: FileaOptionTools
 * @date 2026/9/1816:19
 */
@Component
public class FileOptionTools {


    public static final String FILE_PATH = FileConst.FILE_PATH + "/file";


    @Tool(name = "readFile", description = "Read file content from a file")
    public String readFile(@ToolParam(description = "The name of the file to read") String fileName) {
        try {
            String path = ToolGuard.safePath(FILE_PATH, fileName);
            String s = FileUtil.readUtf8String(path);
            return s;
        } catch (IORuntimeException e) {
           return "Read file failed,Exception:" + e.getMessage();
        } catch (IllegalArgumentException e) {
           return "Read file failed: " + e.getMessage();
        }
    }


    @Tool(name = "writeFile", description = "Write content to a file")
    public String writeFile(@ToolParam(description = "The name of the file to write") String fileName, @ToolParam(description = "The content to write to the file") String content) {
        try {
            String path = ToolGuard.safePath(FILE_PATH, fileName);
            FileUtil.writeUtf8String(content, path);
            return "Write file successfully";
        } catch (IORuntimeException e) {
           return "Write file failed,Exception:" + e.getMessage();
        } catch (IllegalArgumentException e) {
           return "Write file failed: " + e.getMessage();
        }
    }
}
