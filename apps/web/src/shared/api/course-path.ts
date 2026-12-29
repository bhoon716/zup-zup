export const coursesPath = "/api/v1/courses";
export const courseSearchPath = `${coursesPath}/search`;
export const coursePath = (courseKey: string) => `${coursesPath}/${encodeURIComponent(courseKey)}`;
