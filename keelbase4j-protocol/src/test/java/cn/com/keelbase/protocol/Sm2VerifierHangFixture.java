// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.protocol;

/**
 * Stands in for an {@code openssl} that never returns: sleeps past any test timeout, ignores args.
 *
 * <p>代替一个永不返回的 {@code openssl}：睡过测试超时，忽略传入参数。
 */
public final class Sm2VerifierHangFixture {

    private Sm2VerifierHangFixture() {
    }

    public static void main(String[] args) throws InterruptedException {
        Thread.sleep(3_000);
    }
}
