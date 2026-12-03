package com.summy.enchantment.config;

/** 自定义粒子的注册 ID 与原版参数文本。 */
public record CustomParticle(String id, String parameters) {
	public static final int MAX_ID_LENGTH = 256;
	public static final int MAX_PARAMETERS_LENGTH = 2048;
	public static final CustomParticle EMPTY = new CustomParticle("", "");

	public CustomParticle {
		id = id == null ? "" : id.trim();
		parameters = parameters == null ? "" : parameters.trim();
		if (id.length() > MAX_ID_LENGTH || parameters.length() > MAX_PARAMETERS_LENGTH) {
			throw new IllegalArgumentException("自定义粒子描述超过长度限制");
		}
	}

	public boolean isEmpty() {
		return id.isEmpty();
	}
}
