package com.seldon.fitnessagent.tool;

import cn.hutool.core.lang.Assert;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * @author lyx-anning
 * @title: FileOptionToolsTest
 * @date 2026/9/1816:26
 */
class FileOptionToolsTest {


    @Test
    void readFile() {
        FileOptionTools fileOptionTools = new FileOptionTools();
        String s = fileOptionTools.readFile("阿飞.txt");
        Assert.notNull(s);
    }

    @Test
    void writeFile() {
        FileOptionTools fileOptionTools = new FileOptionTools();
        String s = fileOptionTools.writeFile("阿飞.txt", "阿飞是一个爱健身的人");
        Assert.notNull(s);
    }
}