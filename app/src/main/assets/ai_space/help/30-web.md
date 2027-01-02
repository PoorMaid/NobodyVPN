# 网页操作与改数值

## 先看再动

1. read_page 拿正文和可点元素（clickables 里每个带 sel）
2. query 拿某类元素的候选（每项带 sel 与 index）
3. click 用 sel 或 index 精确点，不要用整段文字去撞

## 点击

{"tool":"click","args":{"sel":"[data-nb-ai=\"q2\"]"}}

返回里看 changed：

- changed=true 页面真的变了，继续下一步
- changed=false 没点中，换 sel，或先 scroll 到可见区域再点

## 滚动

{"tool":"scroll","args":{"dir":"down"}}

返回 moved=false 说明已经到底或页面不靠窗口滚动，改找内部滚动容器或用 scroll 到 top。

## 改数值

1. page_data 扫出变量列表，关注 kind 为 num 且路径像游戏状态的项
2. 选中路径后写入：

{"tool":"set_number","args":{"path":"S.S.money","value":91786713,"lock":true,"deep":true}}

返回字段：

- set 是否写进去
- verified 锁后回读是否一致
- watch 是否挂上只读拦截
- hits 定时器回写次数
- deepKeys 改写了多少处本地存档

verified=false 就换路径再试；仍失败就如实说锁不住，不要谎报成功。

## 强锁为什么能扛刷新

锁记录会按站点保存，页面每次加载完成自动重新写入并加锁；deep=true 还会把 localStorage 里含旧数值的存档文本替换掉并备份。服务端存档型游戏客户端改不动，这种情况直接说明。
