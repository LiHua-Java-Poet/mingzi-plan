package com.minzi.plan.middleware;


import com.minzi.plan.model.ExtractedImage;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.content.Media;
import org.springframework.ai.model.SimpleApiKey;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Service;
import org.springframework.util.MimeTypeUtils;

import javax.naming.spi.InitialContextFactory;
import java.util.List;

@Service
@Slf4j
public class ImageDescriptionService {

    @Value("${spring.ai.dashscope.api-key}")
    private String openAiApiKey;

    private OpenAiChatModel multimodalChatModel;

    @PostConstruct
    public void init() {
        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .temperature(0.2d)
                .model("qwen3-vl-plus")
                .build();
        multimodalChatModel = OpenAiChatModel.builder()
                .openAiApi(OpenAiApi.builder()
                        .baseUrl("https://dashscope.aliyuncs.com/compatible-mode/")
                        .apiKey(new SimpleApiKey(openAiApiKey))
                        .build())
                .defaultOptions(options)
                .build();

    }

    public String describe(ExtractedImage image) {
        // 示例：
        // 1. 读取 image.getData()
        // 2. Base64 编码
        // 3. 调用支持图片输入的大模型
        // 4. 返回模型生成的图片描述
        ByteArrayResource imageResource = new ByteArrayResource(image.getData());

        UserMessage userMessage = UserMessage.builder()
                .text("""
                        你是一名专业的文档图片解析助手。请仔细识别图片中的全部可见信息，并按照以下要求输出：
                                                
                        1. 先判断图片类型，例如：截图、流程图、架构图、表格、图表、票据、照片、手写内容、二维码或其他。
                        2. 准确提取图片中的文字、数字、日期、名称、编号、状态、备注等信息，不要遗漏。
                        3. 如果是流程图或架构图，请说明节点名称、层级关系、箭头方向、判断条件和执行顺序。
                        4. 如果是表格，请尽量还原为 Markdown 表格；无法准确识别的单元格使用“[无法识别]”标注。
                        5. 如果是图表，请说明图表标题、坐标轴、图例、数据趋势、关键数值和异常点。
                        6. 如果是票据、合同或单据，请按字段提取，不要猜测图片中没有的信息。
                        7. 对模糊、遮挡、倾斜、低分辨率或无法确认的内容，明确标注“不确定”，不要编造。
                        8. 不要添加图片中不存在的业务背景、结论或推测。
                        9. 输出使用中文纯文本描述，不要多余说明，不要增加任何特殊符号，特别是换行符。
                        """)
                .media(List.of(new Media(MimeTypeUtils.IMAGE_PNG, imageResource)))
                .build();

        ChatResponse response = multimodalChatModel.call(new Prompt(List.of(userMessage)));
        return response.getResult().getOutput().getText();
    }

}
