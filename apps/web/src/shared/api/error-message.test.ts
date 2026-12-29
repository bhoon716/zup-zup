import { expect, it } from "vitest";
import { getApiErrorMessage } from "./error-message";

it("API 응답의 한국어 메시지를 사용하고 내부 예외나 형식이 다른 응답은 기본 문구로 대체한다", () => {
  const fallback = "요청을 처리하지 못했습니다.";
  const message = "이미 구독한 강의입니다.";

  expect(getApiErrorMessage({ response: { data: { message } } }, fallback)).toBe(message);
  for (const error of [
    null,
    new Error("내부 예외"),
    { response: { data: null } },
    { response: { data: { message: "Internal error" } } },
  ]) {
    expect(getApiErrorMessage(error, fallback)).toBe(fallback);
  }
});
