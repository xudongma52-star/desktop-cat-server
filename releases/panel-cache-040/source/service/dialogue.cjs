const AMBIENT_MESSAGES = {
    idle: ['那小箭头又动了。', '这只爪子收哪儿好呢。', '咦？耳朵刚才听见了。', '这地方归我趴。'],
    sleeping: ['呼……', '呼噜噜……', '……小鱼干……', '咕噜……呼……'],
    grooming: ['爪子舔湿，抹一下脸。', '这撮毛怎么还翘着。', '左耳洗过了。右耳。', '尾巴尖也得舔一下。'],
    playing: ['动了！', '我按住了。……跑哪儿了？', '再滚一下，我就扑。', '从这边伸爪够得着。'],
    eating: ['咔嚓。', '爪子底下还有一粒。', '这块大，得歪着头嚼。', '碗边的碎渣也香。'],
    walking: ['去那头闻闻。', '绕过来，还有一边没看。', '刚才就是这儿有动静。', '沿着边走。'],
    running: ['嗖！', '拐弯！', '蹬一下，还能更快。', '再冲一个来回！'],
};
const IDLE_PERIOD_MESSAGES = {
    morning: ['窗台晒热了没？', '外头的鸟这么早就叫了。'],
    noon: ['这块太阳刚好够我趴。', '什么味儿？像鱼。'],
    afternoon: ['太阳挪了半个猫身。', '眯一只眼也看得见。'],
    evening: ['开饭的动静？听听。', '窗玻璃里怎么也有只猫。'],
    night: ['屋里一静，钟就好响。', '黑漆漆的，我看得清。'],
};
const TOUCH_MESSAGES = {
    idle: ['下巴也挠挠。', '嗯，就这儿。', '另一边脸也要。'],
    sleeping: ['嗯……再睡会儿。', '咪……', '……爪子收被窝里。'],
    grooming: ['这边刚舔顺！', '等我洗完脸。', '手上也沾毛了吧。'],
    playing: ['手指头也会动！', '我看见你的手了。', '嘿，抓到一根手指。'],
    eating: ['等我嚼完。', '你手上还有一颗？', '摸可以，碗归我。'],
    walking: ['蹭你一下，接着走。', '借你的手蹭蹭脸。', '绕着你的手走一圈。'],
    running: ['你摸到尾巴尖了！', '追得上我吗？', '等我刹住脚。'],
};
function getDialoguePeriod(hour) {
    if (hour >= 5 && hour < 11)
        return 'morning';
    if (hour >= 11 && hour < 14)
        return 'noon';
    if (hour >= 14 && hour < 18)
        return 'afternoon';
    if (hour >= 18 && hour < 23)
        return 'evening';
    return 'night';
}
function getAmbientMessages(activity, at = new Date()) {
    if (activity === 'idle') {
        return [...AMBIENT_MESSAGES.idle, ...IDLE_PERIOD_MESSAGES[getDialoguePeriod(at.getHours())]];
    }
    return AMBIENT_MESSAGES[activity];
}


module.exports={getAmbientMessages};
