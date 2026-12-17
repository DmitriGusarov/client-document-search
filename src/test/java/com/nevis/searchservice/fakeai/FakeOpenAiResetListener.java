package com.nevis.searchservice.fakeai;

import org.springframework.test.context.TestContext;
import org.springframework.test.context.support.AbstractTestExecutionListener;

/** Resets the shared fakes after every test (registered in META-INF/spring.factories). */
public class FakeOpenAiResetListener extends AbstractTestExecutionListener {

  @Override
  public void afterTestMethod(TestContext testContext) {
    if (testContext.hasApplicationContext()) {
      testContext
          .getApplicationContext()
          .getBeanProvider(FakeOpenAi.class)
          .ifAvailable(FakeOpenAi::reset);
    }
  }
}
