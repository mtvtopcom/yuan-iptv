#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
生成「源直播TV」的频道别名表 channel_alias.json。

用法：
    python3 tools/gen_channel_alias.py                 # 从 GitHub 拉取台标库文件名并生成
    python3 tools/gen_channel_alias.py --imgs txt      # 用本地已保存的文件名清单（每行一个，不含 .png）
    python3 tools/gen_channel_alias.py --out path.json

产物：app/src/main/assets/channel_alias.json
结构：{"__suffix": [...], "<标准名>": ["别名1", "别名2", ...], ...}
- 标准名 = myTVlogo 台标库里的图片文件名（不含 .png），App 用它拼台标 URL；
- 别名 = 订阅源里常见的不同写法；查找时先剪掉清晰度等后缀再按小写查表；
- 别名若本身也是台标库里的标准名，不写入（标准名优先映射到自己）。

生成规则：
1. 央视 / CGTN / CETV / 港澳台 / 省级卫视前缀 / 上海文广(SiTV) / NewTV 等人工整理的映射；
2. 其余冷门台名从 6771 个台标文件名自动派生常见变体：
   去空格、去/换连字符、去掉或补上「频道 / 台」后缀等；与标准名冲突的变体跳过。
"""
import argparse
import json
import re
import sys
import urllib.request
from collections import OrderedDict

REPO_TREE_URL = "https://api.github.com/repos/mytv-android/myTVlogo/git/trees/main?recursive=1"

# 清晰度 / 编码 / 源标记后缀：App 侧在查别名表前会循环剪掉这些后缀，这里同时写入 JSON 便于后续调整
SUFFIXES = [
    "-高码", "-高码率", "-50-FPS", "-50FPS", "-60-FPS", "-60FPS", "-HEVC", "-UHD", "-SDR",
    "-HD", "-FHD", "-SD", "-4K", "-8K", "-高清", "-超清", "-标清", "-蓝光", "-IPV4", "-IPV6",
    "「IPV4」", "「IPV6」", "（IPV4）", "（IPV6）", "(IPV4)", "(IPV6)",
    " 高清", " 超清", " 标清", " 蓝光", " HD", " FHD", " SD", " 4K", " 8K",
    "高清频道", "超清频道", "蓝光频道", "高清", "超清", "标清", "蓝光",
    "FHD", "UHD", "_10m", "_36m", "_120m", "_60fps", "_50fps",
    "Ⓢ", "Ⓣ", "Ⓨ", "Ⓖ", "²",
]

CCTV_THEMES = {
    1: ["综合", "综合频道"],
    2: ["财经", "财经频道"],
    3: ["综艺", "综艺频道"],
    4: ["中文国际", "中文国际频道", "中文国际（亚）", "中文国际(亚)", "中文国际亚洲", "中文国际亚太", "中文国际亚洲版", "中文国际亚"],
    5: ["体育", "体育频道"],
    "5+": ["体育赛事", "体育赛事频道"],
    6: ["电影", "电影频道"],
    7: ["国防军事", "国防军事频道", "军事农业", "军事"],
    8: ["电视剧", "电视剧频道"],
    9: ["纪录", "记录", "纪录频道", "纪录片"],
    10: ["科教", "科教频道"],
    11: ["戏曲", "戏曲频道"],
    12: ["社会与法", "社会与法频道", "法制", "法制频道"],
    13: ["新闻", "新闻频道"],
    14: ["少儿", "少儿频道", "儿童"],
    15: ["音乐", "音乐频道"],
    16: ["奥林匹克", "奥林匹克频道", "奥运", "奥运频道"],
    17: ["农业农村", "农业农村频道", "农业", "农村"],
}

# 人工整理的别名：标准名 -> 别名列表（标准名都必须在台标库中存在，不存在的会在生成时被丢弃并提示）
CURATED = {
    # 央视
    "CCTV1": ["CCTV-1", "CCTV 1", "CCTV-1综合", "CCTV-1 综合", "CCTV1综合", "CCTV1 综合", "央视综合", "央视综合频道", "中央电视台综合频道", "CCTV1综合频道", "CCTV-1综合频道"],
    "CCTV2": ["CCTV-2", "CCTV 2", "CCTV-2财经", "CCTV-2 财经", "CCTV2财经", "CCTV2 财经", "央视财经", "央视财经频道", "中央电视台财经频道", "CCTV2财经频道", "CCTV-2财经频道"],
    "CCTV3": ["CCTV-3", "CCTV 3", "CCTV-3综艺", "CCTV-3 综艺", "CCTV3综艺", "CCTV3 综艺", "央视综艺", "央视综艺频道", "中央电视台综艺频道", "CCTV3综艺频道", "CCTV-3综艺频道"],
    "CCTV4": ["CCTV-4", "CCTV 4", "CCTV-4中文国际", "CCTV-4 中文国际", "CCTV4中文国际", "CCTV4 中文国际", "央视中文国际", "中文国际频道", "中央电视台中文国际频道", "CCTV4中文国际频道", "CCTV-4中文国际频道"],
    "CCTV4欧洲": [
        "CCTV-4欧洲", "CCTV4 欧洲", "CCTV-4 欧洲", "CCTV4欧洲频道", "CCTV-4欧洲频道",
        "CCTV-4中文国际（欧）", "CCTV-4 中文国际（欧）", "CCTV4中文国际（欧）", "CCTV4 中文国际（欧）",
        "CCTV-4中文国际(欧)", "CCTV-4 中文国际(欧)", "CCTV4中文国际(欧)", "CCTV-4中文国际欧", "CCTV-4 中文国际欧",
        "CCTV-4中文国际（欧洲）", "CCTV-4 中文国际（欧洲）", "CCTV4中文国际（欧洲）", "CCTV-4中文国际(欧洲)",
        "CCTV4欧洲版", "CCTV4欧版", "CCTV-4欧洲版", "CCTV-4欧版", "CCTV4欧", "CCTV-4欧",
    ],
    "CCTV4美洲": [
        "CCTV-4美洲", "CCTV4 美洲", "CCTV-4 美洲", "CCTV4美洲频道", "CCTV-4美洲频道",
        "CCTV-4中文国际（美）", "CCTV-4 中文国际（美）", "CCTV4中文国际（美）", "CCTV4 中文国际（美）",
        "CCTV-4中文国际(美)", "CCTV-4 中文国际(美)", "CCTV4中文国际(美)", "CCTV-4中文国际美", "CCTV-4 中文国际美",
        "CCTV-4中文国际（美洲）", "CCTV-4 中文国际（美洲）", "CCTV4中文国际（美洲）", "CCTV-4中文国际(美洲)",
        "CCTV4美洲版", "CCTV4美版", "CCTV-4美洲版", "CCTV-4美版", "CCTV4美", "CCTV-4美",
    ],
    "CCTV4K": ["CCTV-4K", "CCTV 4K", "CCTV4K超高清", "CCTV-4K超高清", "CCTV4K高清", "CCTV-4K 超高清", "央视4K", "央视4K超高清"],
    "CCTV8K": ["CCTV-8K", "CCTV 8K", "CCTV8K超高清", "CCTV-8K超高清", "CCTV8K高清", "CCTV-8K 超高清", "央视8K", "央视8K超高清"],
    "CCTV5": ["CCTV-5", "CCTV 5", "CCTV-5体育", "CCTV-5 体育", "CCTV5体育", "CCTV5 体育", "央视体育", "央视体育频道", "中央电视台体育频道", "CCTV5体育频道", "CCTV-5体育频道"],
    "CCTV5+": ["CCTV-5+", "CCTV 5+", "CCTV-5 +", "CCTV5 +", "CCTV5+体育赛事", "CCTV5+ 体育赛事", "CCTV-5+体育赛事", "CCTV-5+ 体育赛事", "CCTV5+体育赛事频道", "CCTV-5+体育赛事频道", "央视体育赛事", "央视体育赛事频道", "CCTV体育赛事"],
    "CCTV6": ["CCTV-6", "CCTV 6", "CCTV-6电影", "CCTV-6 电影", "CCTV6电影", "CCTV6 电影", "央视电影", "央视电影频道", "中央电视台电影频道", "CCTV6电影频道", "CCTV-6电影频道", "中国电影频道"],
    "CCTV7": ["CCTV-7", "CCTV 7", "CCTV-7国防军事", "CCTV-7 国防军事", "CCTV7国防军事", "CCTV7 国防军事", "央视国防军事", "央视国防军事频道", "CCTV7国防军事频道", "CCTV-7国防军事频道", "CCTV7军事", "CCTV-7军事", "CCTV7军事农业"],
    "CCTV8": ["CCTV-8", "CCTV 8", "CCTV-8电视剧", "CCTV-8 电视剧", "CCTV8电视剧", "CCTV8 电视剧", "央视电视剧", "央视电视剧频道", "中央电视台电视剧频道", "CCTV8电视剧频道", "CCTV-8电视剧频道"],
    "CCTV9": ["CCTV-9", "CCTV 9", "CCTV-9纪录", "CCTV-9 纪录", "CCTV9纪录", "CCTV9 纪录", "CCTV-9记录", "CCTV9记录", "央视纪录", "央视纪录频道", "中央电视台纪录频道", "CCTV9纪录频道", "CCTV-9纪录频道", "CCTV纪录"],
    "CCTV10": ["CCTV-10", "CCTV 10", "CCTV-10科教", "CCTV-10 科教", "CCTV10科教", "CCTV10 科教", "央视科教", "央视科教频道", "中央电视台科教频道", "CCTV10科教频道", "CCTV-10科教频道"],
    "CCTV11": ["CCTV-11", "CCTV 11", "CCTV-11戏曲", "CCTV-11 戏曲", "CCTV11戏曲", "CCTV11 戏曲", "央视戏曲", "央视戏曲频道", "CCTV11戏曲频道", "CCTV-11戏曲频道"],
    "CCTV12": ["CCTV-12", "CCTV 12", "CCTV-12社会与法", "CCTV-12 社会与法", "CCTV12社会与法", "CCTV12 社会与法", "CCTV-12法制", "CCTV12法制", "央视社会与法", "央视社会与法频道", "CCTV12社会与法频道", "CCTV-12社会与法频道"],
    "CCTV13": ["CCTV-13", "CCTV 13", "CCTV-13新闻", "CCTV-13 新闻", "CCTV13新闻", "CCTV13 新闻", "CCTV-13新闻频道", "CCTV13新闻频道", "央视新闻", "央视新闻频道", "中央电视台新闻频道", "CCTV新闻", "CCTV新闻频道"],
    "CCTV14": ["CCTV-14", "CCTV 14", "CCTV-14少儿", "CCTV-14 少儿", "CCTV14少儿", "CCTV14 少儿", "CCTV-14少儿频道", "CCTV14少儿频道", "央视少儿", "央视少儿频道", "中央电视台少儿频道", "CCTV少儿"],
    "CCTV15": ["CCTV-15", "CCTV 15", "CCTV-15音乐", "CCTV-15 音乐", "CCTV15音乐", "CCTV15 音乐", "央视音乐", "央视音乐频道", "CCTV15音乐频道", "CCTV-15音乐频道"],
    "CCTV16": ["CCTV-16", "CCTV 16", "CCTV-16奥林匹克", "CCTV-16 奥林匹克", "CCTV16奥林匹克", "CCTV16 奥林匹克", "CCTV-16奥运", "CCTV16奥运", "央视奥林匹克", "央视奥林匹克频道", "CCTV奥林匹克"],
    "CCTV17": ["CCTV-17", "CCTV 17", "CCTV-17农业农村", "CCTV-17 农业农村", "CCTV17农业农村", "CCTV17 农业农村", "央视农业农村", "央视农业农村频道", "CCTV17农业农村频道", "CCTV-17农业农村频道"],
    # CGTN
    "CGTN": ["CGTN英语", "CGTN-英语", "CGTN 英语", "CGTN新闻", "CGTN主频", "CGTN英语频道", "CGTN频道"],
    "CGTN西语": ["CGTN-西语", "CGTN 西语", "CGTN西班牙语", "CGTN-西班牙语", "CGTN 西班牙语", "CGTN Spanish", "CGTN西语频道", "CGTN西班牙语频道"],
    "CGTN法语": ["CGTN-法语", "CGTN 法语", "CGTN法语频道", "CGTN French", "cgtnfr", "CGTN-fr"],
    "CGTN俄语": ["CGTN-俄语", "CGTN 俄语", "CGTN俄语频道", "CGTN Russian", "cgtnru", "CGTN-ru"],
    "CGTN阿语": ["CGTN-阿语", "CGTN 阿语", "CGTN阿拉伯语", "CGTN-阿拉伯语", "CGTN 阿拉伯语", "CGTN Arabic", "CGTN阿语频道", "CGTN阿拉伯语频道"],
    "CGTN纪录": ["CGTN-纪录", "CGTN 纪录", "CGTN-记录", "CGTN记录", "CGTN纪录片", "CGTN纪录频道", "CGTN Documentary", "cgtndoc", "CGTN-doc"],
    # 中国教育电视台
    "CETV1": ["CETV-1", "CETV 1", "中国教育1", "中国教育1台", "中国教育1频道", "中国教育电视台1", "中国教育电视台1台", "中国教育电视台1频道", "中国教育电视台综合频道", "中国教育台1"],
    "CETV2": ["CETV-2", "CETV 2", "中国教育2", "中国教育2台", "中国教育2频道", "中国教育电视台2", "中国教育电视台2台", "中国教育电视台2频道", "中国教育台2"],
    "CETV3": ["CETV-3", "CETV 3", "中国教育3", "中国教育3台", "中国教育3频道", "中国教育电视台3", "中国教育电视台3台", "中国教育电视台3频道", "中国教育台3"],
    "CETV4": ["CETV-4", "CETV 4", "中国教育4", "中国教育4台", "中国教育4频道", "中国教育电视台4", "中国教育电视台4台", "中国教育电视台4频道", "中国教育台4"],
    # 卫视带省市前缀 / 旧称
    "东方卫视": ["上海东方卫视", "上海卫视", "SiTV东方卫视", "上海卫视东方卫视"],
    "重庆卫视": ["四川重庆卫视", "重庆台"],
    "深圳卫视": ["广东深圳卫视"],
    "东南卫视": ["福建东南卫视"],
    "海南卫视": ["旅游卫视"],
    "厦门卫视": ["福建厦门卫视"],
    "兵团卫视": ["新疆兵团卫视"],
    "康巴卫视": ["四川康巴卫视", "甘孜康巴卫视"],
    "延边卫视": ["吉林延边卫视"],
    "卡酷少儿": ["北京卡酷少儿", "卡酷卡通", "北京卡酷", "卡酷卫视"],
    "北京纪实科教": ["北京纪实", "纪实科教", "BRTV纪实科教", "北京科教", "北京科教频道", "BRTV科教"],
    "农林卫视": ["陕西农林卫视"],
    "海峡卫视": ["福建海峡卫视"],
    "嘉佳卡通": ["广东嘉佳卡通"],
    "金鹰卡通": ["湖南金鹰卡通"],
    "金鹰纪实": ["湖南金鹰纪实"],
    "优漫卡通": ["江苏优漫卡通"],
    "三沙卫视": ["海南三沙卫视"],
    "大湾区卫视": ["广东大湾区卫视"],
    "澳亚卫视": ["澳门澳亚卫视"],
    "安多卫视": ["青海安多卫视"],
    "藏语卫视": ["西藏藏语卫视", "西藏卫视藏语", "西藏藏语频道"],
    "内蒙古蒙语卫视": ["蒙语卫视", "内蒙古蒙语频道", "内蒙蒙语卫视"],
    # 上海文广 SiTV / 上视
    "五星体育": ["上海五星体育", "SiTV五星体育", "SiTV 五星体育", "上视五星体育"],
    "新视觉": ["SiTV新视觉", "SiTV 新视觉"],
    "东方财经": ["上海东方财经", "SiTV东方财经", "SiTV 东方财经", "上海东方财经频道"],
    "动漫秀场": ["上海动漫秀场", "SiTV动漫秀场", "SiTV 动漫秀场"],
    "劲爆体育": ["上海劲爆体育", "SiTV劲爆体育", "SiTV 劲爆体育"],
    "都市剧场": ["上海都市剧场", "SiTV都市剧场", "SiTV 都市剧场"],
    "乐游": ["全纪实", "SiTV乐游", "SiTV 乐游", "全纪实频道"],
    "欢笑剧场": ["上海欢笑剧场", "SiTV欢笑剧场", "SiTV 欢笑剧场"],
    "金色学堂": ["上海金色学堂", "SiTV金色学堂", "SiTV 金色学堂"],
    "魅力足球": ["上海魅力足球", "SiTV魅力足球", "SiTV 魅力足球"],
    "法治天地": ["上海法治天地", "SiTV法治天地", "SiTV 法治天地", "上视法治天地"],
    "生活时尚": ["上海生活时尚", "SiTV生活时尚", "SiTV 生活时尚"],
    "东方影视": ["上海东方影视", "SiTV东方影视", "SiTV 东方影视"],
    "纪实人文": ["上海纪实", "上海纪实人文", "SiTV纪实人文", "SiTV 纪实人文", "纪实人文频道"],
    "上海外语": ["SiTV上海外语", "SiTV 上海外语", "上海外语频道", "ICS", "上海ICS"],
    "第一财经": ["上海第一财经", "SiTV第一财经", "SiTV 第一财经", "第一财经频道"],
    "上海新闻综合": ["上视新闻综合", "上海新闻", "上海新闻频道", "SiTV上海新闻", "SiTV 上海新闻", "上海新闻综合频道", "上视新闻综合频道"],
    "哈哈炫动": ["上海哈哈炫动", "SiTV哈哈炫动", "SiTV 哈哈炫动", "炫动卡通"],
    "上海都市": ["SiTV上海都市", "SiTV 上海都市", "上海都市频道", "上视上海都市", "上视都市"],
    "七彩戏剧": ["上海七彩戏剧", "SiTV七彩戏剧", "SiTV 七彩戏剧", "七彩戏剧频道"],
    "游戏风云": ["上海游戏风云", "SiTV游戏风云", "SiTV 游戏风云", "游戏风云频道"],
    "求索纪录": ["华数求索纪录", "求索记录", "华数求索记录"],
    "求索科学": ["华数求索科学"],
    "求索生活": ["华数求索生活"],
    "求索动物": ["华数求索动物"],
    "快乐垂钓": ["湖南快乐垂钓", "快乐垂钓频道"],
    "茶频道": ["湖南茶频道", "湖南茶", "茶频道湖南"],
    "书画": ["书画频道", "中数书画", "中数书画频道"],
    "中华美食": ["青岛中华美食", "中华美食频道"],
    "山东教育": ["山东教育台", "山东教育频道", "山东教育电视台", "山东教育卫视", "山东教育电视台综合频道"],
    "湖南爱晚": ["爱晚", "湖南爱晚频道", "湖南爱晚台"],
    "云南都市": ["云南都市频道"],
    "云南娱乐": ["云南娱乐频道"],
    "云南影视": ["云南影视频道"],
    "云南康旅": ["云南康旅频道"],
    "云南少儿": ["云南少儿频道"],
    "澜湄国际": ["云南澜湄国际", "云南澜湄国际卫视", "云南国际", "云南国际频道", "澜湄国际频道", "云南卫视澜湄"],
    # 港澳台 / 境外华语
    "翡翠台": ["TVB翡翠", "TVB翡翠台", "TVB 翡翠台", "无线翡翠台", "翡翠", "翡翠台频道"],
    "明珠台": ["TVB明珠", "TVB明珠台", "TVB 明珠台", "无线明珠台", "明珠", "明珠台频道"],
    "无线新闻": ["TVB无线新闻", "TVB无线新闻台", "TVB 无线新闻", "TVB 无线新闻台", "无线新闻台", "TVB新闻台", "无线新闻频道", "TVB无线新闻频道"],
    "TVB Plus": ["TVBPlus", "TVB+", "TVB +", "TVB Plus频道", "TVBPlus频道", "无线Plus"],
    "凤凰中文": ["凤凰中文台", "凤凰卫视中文", "凤凰卫视中文台", "凤凰卫视中文频道", "凤凰中文频道", "凤凰卫视中文台HD"],
    "凤凰资讯": ["凤凰资讯台", "凤凰卫视资讯", "凤凰卫视资讯台", "凤凰卫视资讯频道", "凤凰资讯频道", "凤凰资讯台HD"],
    "凤凰香港": ["凤凰香港台", "凤凰卫视香港", "凤凰卫视香港台", "凤凰卫视香港频道", "凤凰香港频道"],
    "凤凰卫视": ["凤凰卫视台", "凤凰卫视频道", "凤凰卫视中文台HD"],
    "澳视澳门": ["澳视澳门台", "澳门澳视", "澳视澳门频道"],
    "天映经典": ["CCM", "CCM天映经典", "CCM 天映经典", "天映经典台", "天映经典频道"],
    "纬来综合台": ["纬来综合", "纬来综合频道"],
    "纬来戏剧台": ["纬来戏剧", "纬来戏剧频道"],
    "纬来日本台": ["纬来日本", "纬来日本频道"],
    "纬来电影台": ["纬来电影", "纬来电影频道"],
    "纬来体育台": ["纬来体育", "纬来体育频道"],
    "纬来精彩": ["纬来精彩台", "纬来精采", "纬来精采台", "纬来精彩频道"],
}

# 台标库里以 "CCTV-" 开头的付费/专业频道：补 "CCTVxxx / CCTV xxx / 央视xxx" 写法
CCTV_DASH_RE = re.compile(r"^CCTV-(.+)$")
CJK_RE = re.compile(r"[\u4e00-\u9fff]")


def fetch_imgs_from_github():
    req = urllib.request.Request(REPO_TREE_URL, headers={"User-Agent": "gen-channel-alias"})
    with urllib.request.urlopen(req, timeout=60) as resp:
        tree = json.load(resp)
    if tree.get("truncated"):
        raise SystemExit("GitHub tree is truncated; cannot enumerate all logo files")
    names = []
    for node in tree["tree"]:
        path = node["path"]
        if path.startswith("img/") and path.lower().endswith(".png"):
            names.append(path[4:-4].strip())
    return names


def load_imgs(path):
    with open(path, encoding="utf-8", errors="ignore") as f:
        return [line.strip() for line in f if line.strip()]


def build(imgs):
    # 原样文件名集合（大小写不敏感判重）
    canon = {}
    for n in imgs:
        canon.setdefault(n.lower(), n)
    lookup = {}
    stats = {"dropped_alias_same_as_canon": 0, "dropped_key_missing": 0, "curated_alias": 0, "auto_alias": 0}

    def add(key, alias):
        alias = " ".join(alias.split())
        key = key.strip()
        if not alias or alias.lower() == key.lower():
            return
        # 别名本身是另一张台标的标准名 -> 让标准名映射到它自己
        if alias.lower() in canon:
            stats["dropped_alias_same_as_canon"] += 1
            return
        prev = lookup.get(alias.lower())
        if prev is None:
            lookup[alias.lower()] = key
        # 已存在则保留先写入的（人工映射先于自动变体）

    # 1) 央视各频道
    for num, themes in CCTV_THEMES.items():
        key = f"CCTV{num}"
        if key.lower() not in canon:
            print(f"[warn] CCTV 标准名缺失: {key}", file=sys.stderr)
            continue
        forms = [f"CCTV{num}", f"CCTV-{num}", f"CCTV {num}"]
        if str(num).endswith("+"):
            forms = [key, f"CCTV-{num}", f"CCTV {num}", f"CCTV-{num[:-1]} +", f"CCTV{num[:-1]} +"]
        for form in forms:
            add(key, form)
            for t in themes:
                add(key, f"{form}{t}")
                add(key, f"{form} {t}")
        for t in themes:
            add(key, f"央视{t}")
            add(key, f"央视{t}频道")
            add(key, f"中央电视台{t}")
            add(key, f"中央电视台{t}频道")

    # 2) 人工整理表
    for key, aliases in CURATED.items():
        if key.lower() not in canon:
            stats["dropped_key_missing"] += 1
            print(f"[warn] 标准名不在台标库，跳过: {key}", file=sys.stderr)
            continue
        for a in aliases:
            add(canon[key.lower()], a)
            stats["curated_alias"] += 1

    # 3) 台标库中 CCTV-xxx 专业频道
    for low, name in canon.items():
        m = CCTV_DASH_RE.match(name)
        if not m:
            continue
        x = m.group(1).strip()
        for a in (f"CCTV{x}", f"CCTV {x}", f"央视{x}", f"央视{x}频道"):
            add(name, a)

    # 4) 冷门台名自动派生
    curated_keys_lower = {k.lower() for k in CURATED}
    for low, name in canon.items():
        if low in curated_keys_lower or CCTV_DASH_RE.match(name):
            continue
        variants = set()
        # 分隔符：空格 / 连字符
        if " " in name:
            variants.add(name.replace(" ", ""))
            variants.add(name.replace(" ", "-"))
        if "-" in name:
            variants.add(name.replace("-", ""))
            variants.add(name.replace("-", " "))
        # 后缀带不带「频道 / 台」
        if name.endswith("频道") and len(name) > 3:
            variants.add(name[:-2].strip())
        if name.endswith("台") and len(name) > 2:
            variants.add(name[:-1].strip())
        if CJK_RE.search(name):
            if not name.endswith(("频道", "台", "卫视")):
                variants.add(name + "频道")
                variants.add(name + "台")
            # 本地台常见写法：去掉末尾「电视台」
            if name.endswith("电视台") and len(name) > 4:
                variants.add(name[:-3])
        added_any = False
        for v in variants:
            if v and v.lower() != low and v.lower() not in canon:
                before = len(lookup)
                add(name, v)
                if len(lookup) > before:
                    stats["auto_alias"] += 1
                    added_any = True

    # 输出：标准名 -> 别名列表；所有台标库标准名都作为 key 写入（无别名的写空数组），
    # 这样 App 侧查表可以把源里的大小写差异也归一到图片文件名的精确大小写。
    out = OrderedDict()
    out["__suffix"] = SUFFIXES
    by_key = {}
    for alias_low, key in lookup.items():
        by_key.setdefault(key, []).append(alias_low)
    for key in sorted(canon.values(), key=lambda s: (s.lower(), s)):
        out[key] = sorted(set(by_key.get(key, [])))
    return out, stats, canon


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--imgs", help="本地台标文件名清单（每行一个，不含 .png）；不传则从 GitHub 读取")
    ap.add_argument("--out", default="app/src/main/assets/channel_alias.json")
    args = ap.parse_args()

    imgs = load_imgs(args.imgs) if args.imgs else fetch_imgs_from_github()
    print(f"台标文件名: {len(imgs)}")
    out, stats, canon = build(imgs)
    keys = [k for k in out if k != "__suffix"]
    total_aliases = sum(len(v) for k, v in out.items() if k != "__suffix")
    text = json.dumps(out, ensure_ascii=False, separators=(",", ":"))
    with open(args.out, "w", encoding="utf-8") as f:
        f.write(text)
    print(f"输出: {args.out}  {len(text.encode('utf-8')) / 1024:.1f} KB")
    print(f"标准名(有别名): {len(keys)}  别名总数: {total_aliases}  {stats}")

    # 覆盖率自测：给一段名称，看能不能映射到台标库里存在的标准名
    lookup = {}
    for k, vs in out.items():
        if k == "__suffix":
            continue
        for v in vs:
            lookup.setdefault(v, k)

    def resolve(raw):
        s = " ".join(raw.split())
        changed, guard = True, 0
        while changed and guard < 8:
            changed, guard = False, guard + 1
            s = s.strip()
            for suf in SUFFIXES:
                if len(s) > len(suf) and s.lower().endswith(suf.lower()):
                    s = s[: -len(suf)].strip()
                    changed = True
        k = lookup.get(s.lower())
        if k:
            return k
        m = re.match(r"^CCTV[\s\-_]?(\d{1,2})(\+)?.*$", s, re.I)
        if m:
            return "CCTV" + m.group(1) + ("+" if m.group(2) else "")
        return s

    for path in sys.argv[1:]:
        pass
    print("自测示例:")
    for raw in ["CCTV-1 综合", "CCTV-13 新闻", "CCTV-4 中文国际（欧）", "CCTV-4 中文国际（美） Ⓢ",
                "CCTV5+ 体育赛事", "上海东方卫视", "凤凰卫视中文台", "TVB翡翠台 高清",
                "湖南都市频道", "云南都市频道", "上视新闻综合", "纬来日本", "CCTV第一剧场",
                "蒙语卫视", "CGTN西班牙语", "中国教育电视台1频道", "FZTV-1 News 新闻综合频道"]:
        r = resolve(raw)
        print(f"  {raw!r:32} -> {r!r:16} 台标库存在={r.lower() in canon}")


if __name__ == "__main__":
    main()
