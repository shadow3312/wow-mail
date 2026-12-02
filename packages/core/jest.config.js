/** @type {import('jest').Config} */
module.exports = {
  testEnvironment: 'node',
  testMatch: ['**/*.test.ts'],
  transform: {
    '\.ts$': ['babel-jest', { presets: ['babel-preset-expo'] }],
  },
  clearMocks: true,
};
