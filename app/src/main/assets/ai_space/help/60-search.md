# 联网搜索

搜索走的是免费网页搜索，不需要密钥，默认必应。

## 搜索

{"tool":"search","args":{"query":"地铁逃生 2 攻略"}}

返回按序号排好的结果：

[1] 标题
    网址
    摘要
[2] ...

- 可选 page 指定第几页，engine 指定引擎（bing / duckduckgo / mojeek / custom）
- 引擎在「AI 助手 · 搜索引擎」里换，默认必应
- 自定义模板用 {q} 代表搜索词、{page} 代表页码、{offset} 代表偏移

## 打开某一条读正文

{"tool":"search_open","args":{"index":2}}

页面会切到那一条的网址，然后用 read_page 读文字，需要还能继续点、填、翻页。

## 换页

{"tool":"search_next","args":{}}
{"tool":"search_prev","args":{}}

## 找不到结果时

1. 换引擎再搜一次
2. 换关键词，少用长句
3. 直接 search_open 一个已知网址，或 open_url 打开后 read_page
