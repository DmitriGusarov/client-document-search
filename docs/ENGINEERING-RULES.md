Write good tests first

Add the missing tests before refactoring, so you have a safety net.
Test edge cases and boundaries. For a 30-day limit, test 29, 30 and 31 days.
Give tests descriptive names and meaningful assertions.
Avoid redundant tests and heavy mocking. Test actual behaviour and outcomes, not whether a method was called.
Use coverage as a guide only. A high percentage doesn't mean the tests are good. Every test should have a clear purpose and be able to catch a real defect.
Respect the architecture

Keep the entry point (for example, controllers), application layer, domain layer and infrastructure clearly separated.
Make sure dependencies point in the right direction. Business logic shouldn't depend directly on persistence or other infrastructure details.
Give each class and method one clear responsibility, remove duplication, and apply SOLID where it helps.
Don't add abstractions or complexity without a clear benefit. Don't over-engineer.
Make sure your refactoring improves code quality. Renaming classes and methods alone doesn't count.
Check that each method really meets the requirements.
Review all AI-generated code

If you use AI tools, read every line of generated code and every generated test. Understand what it does and check that it's correct for this codebase.
Remove dead code, unused methods and variables, and unnecessary complexity.
Be able to explain every line in the final solution.
Work in small steps

Make small, incremental changes and run the relevant tests after each one.
When the refactoring is done, run the full test suite.
Review the whole solution, including the tests, before you finish. Passing tests don't prove the tests are testing the right things.
Explain your thinking

Say what you're doing and, more importantly, why.
Be ready to justify your decisions, and consider the interviewer's suggestions and alternative approaches.
Prioritise critical problems over cosmetic ones.
